/*
 * gMark: A domain- and query language-independent query workload generator and query language utility library.
 * Copyright (C) 2026 Paul Rodenburg.
 * GitHub Repository: https://github.com/paul-rodenburg/gMark-extended
 *
 * gMark is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * gMark is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package dev.roanh.gmark.client;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

import dev.roanh.gmark.exception.ConfigException;
import dev.roanh.gmark.gen.benchmark.Benchmark;
import dev.roanh.gmark.gen.benchmark.BenchmarkParser;
import dev.roanh.gmark.gen.benchmark.Benchmark.Variant;
import dev.roanh.gmark.lang.QueryLanguage;
import dev.roanh.util.Dialog;
import dev.roanh.util.FileSelector;
import dev.roanh.util.FileSelector.FileExtension;

/**
 * Loads benchmark manifests and previews their query variants.
 */
public class BenchmarkTab extends JPanel{
	private static final long serialVersionUID = -7806116640679412583L;
	private static final FileExtension JSON_EXT = FileSelector.registerFileExtension("Benchmark JSON Files", "json");

	private final JButton load = new JButton("Load Benchmark");
	private final JTextArea summary = new JTextArea(5, 0);
	private final JTextArea statement = new JTextArea();
	private final VariantTableModel variants = new VariantTableModel();
	private final JTable table = new JTable(variants);

	public BenchmarkTab(){
		super(new BorderLayout(0, 6));
		setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

		JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
		toolbar.add(load);
		load.addActionListener(_->openBenchmark());

		summary.setEditable(false);
		summary.setLineWrap(true);
		summary.setWrapStyleWord(true);
		summary.setText("Load a benchmark JSON file to inspect its dataset and queries.");
		JScrollPane details = new JScrollPane(summary);
		details.setBorder(BorderFactory.createTitledBorder("Benchmark Configuration"));
		JPanel header = new JPanel(new BorderLayout(0, 6));
		header.add(toolbar, BorderLayout.PAGE_START);
		header.add(details, BorderLayout.CENTER);
		add(header, BorderLayout.PAGE_START);

		table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		table.setFillsViewportHeight(true);
		DefaultTableCellRenderer renderer = new DefaultTableCellRenderer();
		renderer.putClientProperty("html.disable", true);
		table.setDefaultRenderer(Object.class, renderer);
		table.getSelectionModel().addListSelectionListener(event->{
			if(!event.getValueIsAdjusting()){
				int row = table.getSelectedRow();
				statement.setText(row < 0 ? "" : variants.rows.get(row).variant().statement());
				statement.setCaretPosition(0);
			}
		});
		JScrollPane queryList = new JScrollPane(table);
		queryList.setBorder(BorderFactory.createTitledBorder("Query Variants"));

		statement.setEditable(false);
		statement.setLineWrap(true);
		statement.setWrapStyleWord(true);
		JScrollPane preview = new JScrollPane(statement);
		preview.setBorder(BorderFactory.createTitledBorder("Query Statement"));

		JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, queryList, preview);
		split.setResizeWeight(0.55);
		add(split, BorderLayout.CENTER);
	}

	private void openBenchmark(){
		Path file = Dialog.showFileOpenDialog(JSON_EXT);
		if(file != null){
			loadBenchmark(file);
		}
	}

	void loadBenchmark(Path file){
		load.setEnabled(false);
		new SwingWorker<Benchmark, Void>(){
			@Override
			protected Benchmark doInBackground() throws ConfigException{
				return BenchmarkParser.parse(file);
			}

			@Override
			protected void done(){
				load.setEnabled(true);
				try{
					showBenchmark(get());
				}catch(InterruptedException e){
					Thread.currentThread().interrupt();
				}catch(ExecutionException e){
					Dialog.showErrorDialog("Failed to load benchmark: " + e.getCause().getMessage());
				}
			}
		}.execute();
	}

	private void showBenchmark(Benchmark benchmark){
		var dataset = benchmark.dataset();
		var runs = benchmark.runs();
		summary.setText(benchmark.name() + (benchmark.description().isEmpty() ? "" : "\n" + benchmark.description()) +
			"\nDataset (" + dataset.format().name().toLowerCase(Locale.ROOT) + "): " + dataset.path() +
			"\nWarmups: " + runs.warmups() + "   Measured runs: " + runs.iterations() +
			"\nQuery cases: " + benchmark.queries().size());
		summary.setCaretPosition(0);
		table.clearSelection();
		variants.setBenchmark(benchmark);
		table.setRowSelectionInterval(0, 0);
	}

	private static final class VariantTableModel extends AbstractTableModel{
		private static final long serialVersionUID = 1L;
		private static final List<String> COLUMNS = List.of("Query ID", "Family", "Language");

		private List<Row> rows = List.of();

		private void setBenchmark(Benchmark benchmark){
			List<Row> newRows = new ArrayList<>();
			for(var query : benchmark.queries()){
				for(var variant : query.variants()){
					newRows.add(new Row(query.id(), query.family(), variant));
				}
			}
			rows = newRows;
			fireTableDataChanged();
		}

		@Override
		public int getRowCount(){
			return rows.size();
		}

		@Override
		public int getColumnCount(){
			return COLUMNS.size();
		}

		@Override
		public String getColumnName(int column){
			return COLUMNS.get(column);
		}

		@Override
		public Object getValueAt(int row, int column){
			Row data = rows.get(row);
			return switch(column){
				case 0 -> data.id();
				case 1 -> data.family();
				case 2 -> data.variant().language() == QueryLanguage.PGQ ? "SQL/PGQ" : data.variant().language().name();
				default -> throw new IndexOutOfBoundsException(column);
			};
		}

		private record Row(String id, String family, Variant variant){
		}
	}
}
