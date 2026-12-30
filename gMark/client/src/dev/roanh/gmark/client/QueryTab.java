/*
 * gMark: A domain- and query language-independent query workload generator and query language utility library.
 * Copyright (C) 2021  Roan Hofland (roan@roanh.dev).  All rights reserved.
 * GitHub Repository: https://github.com/RoanH/gMark
 *
 * gMark is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * gMark is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package dev.roanh.gmark.client;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.TransferHandler;

import dev.roanh.gmark.exception.ConfigException;
import dev.roanh.gmark.exception.GenerationException;
import dev.roanh.gmark.gen.shape.QueryShape;
import dev.roanh.gmark.gen.workload.ConfigParser;
import dev.roanh.gmark.gen.workload.Configuration;
import dev.roanh.gmark.gen.workload.OutputWriter;
import dev.roanh.gmark.gen.workload.QueryGenerator;
import dev.roanh.gmark.gen.workload.QueryGenerator.ProgressListener;
import dev.roanh.gmark.gen.workload.Workload;
import dev.roanh.gmark.gen.workload.gql.WorkloadGQL;
import dev.roanh.gmark.gen.workload.pgq.WorkloadPGQ;
import dev.roanh.gmark.output.ConcreteSyntax;
import dev.roanh.gmark.query.PathSelection;
import dev.roanh.gmark.query.Query;
import dev.roanh.gmark.query.QuerySet;
import dev.roanh.gmark.type.Selectivity;
import dev.roanh.gmark.util.Util;
import dev.roanh.util.Dialog;
import dev.roanh.util.FileSelector;
import dev.roanh.util.FileSelector.FileExtension;

/**
 * Panel to display information about a workload
 * as well as to facilitate generating a query workload.
 * @author Roan
 */
public class QueryTab extends JPanel{
	/**
	 * Serial ID.
	 */
	private static final long serialVersionUID = -7906116640679412583L;
	/**
	 * File extension for xml files.
	 */
	private static final FileExtension XML_EXT = FileSelector.registerFileExtension("Configuration Files", "xml");
	/**
	 * Executor used to run query generation tasks.
	 */
	private static final ExecutorService executor = Executors.newSingleThreadExecutor();
	/**
	 * Panel showing information about the loaded gMark configuration.
	 */
	private JPanel info = new JPanel(new GridLayout(1, 0));
	/**
	 * Panel showing information about the generated query workload.
	 */
	private JPanel queries = new JPanel(new BorderLayout());
	/**
	 * Button to save the generated queries.
	 */
	private JButton save = new JButton("Save generated workload");
	/**
	 * The most recently generated set of queries.
	 */
	private QuerySet data = null;
	private Long generationSeed;
	private final JLabel seedStatus = new JLabel("Seed: Random");
	private final JButton clearSeed = new JButton("Clear Seed");

	/**
	 * Constructs a new query tab.
	 */
	public QueryTab(){
		super(new BorderLayout());
		
		info.setBorder(BorderFactory.createTitledBorder("Workload Info"));
		info.add(new JLabel("Drop a workload XML file here or choose Open Configuration."));
		this.add(info, BorderLayout.PAGE_START);
		setTransferHandler(new ConfigurationDropHandler());

		queries.setBorder(BorderFactory.createTitledBorder("Queries"));
		queries.add(new JLabel("No workload generated, please generate one..."), BorderLayout.PAGE_START);
		this.add(queries, BorderLayout.CENTER);
		
		JPanel buttons = new JPanel(new GridLayout(1, 0));
		
		JButton open = new JButton("Open Configuration");
		buttons.add(open);
		open.addActionListener(_->openWorkload());
		
		save.setEnabled(false);
		buttons.add(save);
		save.addActionListener(_->saveWorkload());
		
		JButton setSeed = new JButton("Set Seed");
		setSeed.addActionListener(_->promptForSeed());
		clearSeed.setEnabled(false);
		clearSeed.addActionListener(_->setGenerationSeed(null));
		JPanel seedControls = new JPanel(new FlowLayout(FlowLayout.LEADING));
		seedControls.add(setSeed);
		seedControls.add(clearSeed);
		seedControls.add(seedStatus);

		JPanel controls = new JPanel(new BorderLayout());
		controls.setBorder(BorderFactory.createTitledBorder("Controls"));
		controls.add(buttons, BorderLayout.PAGE_START);
		controls.add(seedControls, BorderLayout.CENTER);
		this.add(controls, BorderLayout.PAGE_END);
	}

	private void promptForSeed(){
		String input = JOptionPane.showInputDialog(this, "Enter a signed 64-bit integer seed.",
			generationSeed == null ? "" : generationSeed.toString());
		if(input != null){
			try{
				setGenerationSeed(Long.parseLong(input.strip()));
			}catch(NumberFormatException e){
				Dialog.showErrorDialog("The seed must be a signed 64-bit integer.");
			}
		}
	}

	private void setGenerationSeed(Long seed){
		generationSeed = seed;
		seedStatus.setText("Seed: " + (seed == null ? "Random" : seed));
		clearSeed.setEnabled(seed != null);
	}
	
	/**
	 * Saves the most recently generated workload by prompting
	 * the user for a folder to save to.
	 */
	private void saveWorkload(){
		QuerySet workload = data;
		Path folder = Dialog.showFolderOpenDialog();
		if(folder == null){
			return;
		}
		try{
			if(!Util.isEmpty(folder) && !Dialog.showConfirmDialog("The selected folder is not empty, some files\nmay be overwritten, do you want to continue?")){
				return;
			}
			OutputWriter.writeGeneratedQueries(workload, folder, Arrays.asList(ConcreteSyntax.values()), true);
		}catch(IOException e){
			Dialog.showErrorDialog("Failed to save queries: " + e.getMessage());
		}
	}
	
	/**
	 * Prompts the user for a gMark configuration file to open.
	 */
	private void openWorkload(){
		Path file = Dialog.showFileOpenDialog(XML_EXT);
		if(file != null){
			loadWorkload(file);
		}
	}

	private final class ConfigurationDropHandler extends TransferHandler{
		private static final long serialVersionUID = 1L;

		@Override
		public boolean canImport(TransferSupport support){
			if(!support.isDataFlavorSupported(DataFlavor.javaFileListFlavor)){
				return false;
			}
			if(support.isDrop()){
				if((support.getSourceDropActions() & COPY) == 0){
					return false;
				}
				support.setDropAction(COPY);
			}
			return true;
		}

		@Override
		public boolean importData(TransferSupport support){
			if(!canImport(support)){
				return false;
			}
			try{
				Object data = support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
				if(data instanceof List<?> files && files.size() == 1 && files.getFirst() instanceof File file &&
					file.isFile() && file.getName().toLowerCase(Locale.ROOT).endsWith(".xml")){
					loadWorkload(file.toPath());
					return true;
				}
				Dialog.showErrorDialog("Drop one workload XML file.");
			}catch(UnsupportedFlavorException | IOException e){
				Dialog.showErrorDialog("Failed to read the dropped file: " + e.getMessage());
			}
			return false;
		}
	}

	void loadWorkload(Path file){
		try{
			Configuration config = ConfigParser.parse(file);
			info.removeAll();
			JTabbedPane workloads = new JTabbedPane();
			workloads.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
			info.add(workloads);
			for(Workload wl : config.getWorkloads()){
				JPanel wlInfo = new JPanel(new BorderLayout());
				String title = wl.getType().getName() + " Workload " + wl.getID();

				JPanel details = new JPanel(new GridLayout(0, 2));
				details.add(new JLabel("Size: " + wl.getSize()));
				details.add(new JLabel("Conjuncts: " + wl.getMinConjuncts() + " - " + wl.getMaxConjuncts()));
				details.add(new JLabel("Arity: " + wl.getMinArity() + " - " + wl.getMaxArity()));
				details.add(new JLabel("Multiplicity (star probability): " + wl.getStarProbability()));
				details.add(new JLabel("Selectivity: " + wl.getSelectivities().stream().map(Selectivity::getName).reduce((a, b)->a + ", " + b).orElse("-")));
				details.add(new JLabel("Shapes: " + wl.getShapes().stream().map(QueryShape::getName).reduce((a, b)->a + ", " + b).orElse("-")));
				if(wl instanceof WorkloadPGQ pgq){
					details.add(new JLabel("Maximum diameter: " + pgq.getMaxSelectivityGraphLength()));
					details.add(new JLabel("Maximum recursion: " + pgq.getMaxRecursion()));
				}
				if(wl instanceof WorkloadGQL gql){
					details.add(new JLabel("Maximum diameter: " + gql.getMaxSelectivityGraphLength()));
					details.add(new JLabel("Maximum recursion: " + gql.getMaxRecursion()));
				}
				if(wl.getNavigation() != null){
					var options = wl.getNavigation();
					title += " • Navigation";
					if(options.bounds() != null) details.add(new JLabel("Step bounds: " + options.bounds().quantifier()));
					details.add(new JLabel("Shortest probability: " + options.shortest()));
					if(options.repeatedPattern() != null) details.add(new JLabel((options.joined() ? "Joined pattern" : "Multi-edge") + " probability: " + options.repeatedPattern()));
					if(options.filter() != null) details.add(new JLabel("Step filter: " + options.filter() + " (probability " + options.filterProbability() + ")"));
				}
				wlInfo.add(details, BorderLayout.CENTER);

				boolean supported = wl.getType().supportsGeneration();
				JButton gen = new JButton(supported ? "Generate queries" : "Generation unavailable");
				gen.setEnabled(supported);
				if(!supported){
					gen.setToolTipText(wl.getType().getName() + " workload generation is not yet implemented.");
				}
				wlInfo.add(gen, BorderLayout.PAGE_END);
				gen.addActionListener(_->genWorkload(wl));

				workloads.addTab(title, wlInfo);
			}
			this.revalidate();
			this.repaint();
		}catch(ConfigException e){
			Dialog.showErrorDialog("Failed to load configuration file: " + e.getMessage());
		}
	}

	/**
	 * Generates a set queries for the given workload.
	 * @param wl The workload to generate queries for.
	 */
	private void genWorkload(Workload wl){
		Long seed = generationSeed;
		executor.execute(()->{
			try{
				JProgressBar progress = new JProgressBar(0, wl.getSize());
				ProgressListener listener = (done, _)->{
					progress.setValue(done);
					progress.repaint();
				};
				
				SwingUtilities.invokeLater(()->{
					queries.removeAll();
					JPanel content = new JPanel(new FlowLayout(FlowLayout.CENTER));
					content.add(progress);
					queries.add(content, BorderLayout.CENTER);
					queries.revalidate();
					queries.repaint();
				});
				
				QuerySet queryData = seed == null ? QueryGenerator.generateQueries(wl, listener) :
					QueryGenerator.generateSeededQueries(wl, seed, listener);
				var preview = switch(wl.getType()){
					case GQL -> ConcreteSyntax.GQL;
					case PGQ -> ConcreteSyntax.PGQ;
					default -> ConcreteSyntax.SQL;
				};
				var statements = queryData.getQueries().stream().map(preview::convert).toList();
				
				SwingUtilities.invokeLater(()->{
					data = queryData;
					queries.removeAll();
					JTabbedPane queryTabs = new JTabbedPane();
					queryTabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
					for(int i = 0; i < data.size(); i++){
						Query query = data.get(i);

						JTextArea sql = new JTextArea(statements.get(i));
						sql.setLineWrap(true);
						sql.setEditable(false);
						// Let file drops reach the tab while keeping text copying enabled.
						sql.setDropTarget(null);
						sql.setBackground(this.getBackground());

						JTextArea rule = new JTextArea(query.toString());
						rule.setLineWrap(true);
						rule.setEditable(false);
						rule.setDropTarget(null);
						rule.setBackground(this.getBackground());

						JPanel queryTab = new JPanel(new BorderLayout());
						queryTab.add(rule, BorderLayout.PAGE_START);
						queryTab.add(new JScrollPane(sql), BorderLayout.CENTER);

						queryTabs.addTab("Query " + i, queryTab);
					}
					
					JPanel details = new JPanel(new GridLayout(0, 1));
					details.add(new JLabel("Generation seed: " + (seed == null ? "Random" : seed)));
					details.add(new JLabel("Generation Time: " + data.getGenerationTime() + "ms"));
					details.add(new JLabel("Projected variables: " + data.getMinArity() + " - " + data.getMaxArity() + " (" + data.getBinaryQueryCount() + " queries are binary)"));
					if(wl.getNavigation() != null){
						var steps = data.getQueries().stream().map(Query::getNavigation).filter(Objects::nonNull).toList();
						long shortest = steps.stream().filter(s->s.selection() == PathSelection.ANY_SHORTEST).count();
						long filters = steps.stream().filter(s->s.filter().isPresent()).count();
						details.add(new JLabel("Navigation: " + steps.size() + " queries, " + shortest +
							" with a distance column, " + filters + " with a step filter"));
					}
					details.add(new JLabel("Number of conjuncts: " + data.getMinConjuncts() + " - " + data.getMaxConjuncts()));
					
					StringBuilder buffer = new StringBuilder("Shapes: ");
					for(QueryShape shape : QueryShape.values()){
						buffer.append(shape.getName());
						buffer.append(String.format(" (%.0f%%)", 100.0D * data.getShapeFraction(shape)));
						buffer.append(", ");
					}
					buffer.delete(buffer.length() - 2, buffer.length());
					details.add(new JLabel(buffer.toString()));
					
					buffer = new StringBuilder("Selectivities: ");
					for(Selectivity sel : Selectivity.values()){
						buffer.append(sel.getName());
						buffer.append(String.format(" (%.0f%%)", 100.0D * data.getSelectivityFraction(sel)));
						buffer.append(", ");
					}
					buffer.delete(buffer.length() - 2, buffer.length());
					details.add(new JLabel(buffer.toString()));
					
					queries.add(details, BorderLayout.PAGE_START);
					queries.add(queryTabs, BorderLayout.CENTER);
					
					save.setEnabled(true);
					queries.revalidate();
					queries.repaint();
				});
			}catch(GenerationException | IllegalArgumentException e){
				SwingUtilities.invokeLater(()->Dialog.showErrorDialog("Failed to generate queries: " + e.getMessage()));
			}
		});
	}
}
