package com.cg.filescanner.ui;

import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TableRow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.cg.filescanner.databinding.ActivityExcelEditorBinding;
import com.cg.filescanner.engine.XlsxWorkbook;
import com.cg.filescanner.util.DeviceFilesRepository;
import com.cg.filescanner.util.ScanStorageRepository;
import com.google.android.material.chip.Chip;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ExcelEditorActivity extends AppCompatActivity {

    private ActivityExcelEditorBinding binding;
    private DeviceFilesRepository filesRepo;
    private ScanStorageRepository scanRepo;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private String fileName;
    private String filePath;
    private String fileUri;
    private boolean isCsv;
    private boolean isLegacyXls;

    private final List<XlsxWorkbook.SheetData> sheets = new ArrayList<>();
    private int currentSheetIndex = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityExcelEditorBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbarExcel.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbarExcel.setNavigationOnClickListener(v -> finish());

        filesRepo = new DeviceFilesRepository(this);
        scanRepo = new ScanStorageRepository(this);

        fileName = getIntent().getStringExtra("file_name");
        filePath = getIntent().getStringExtra("file_path");
        fileUri = getIntent().getStringExtra("file_uri");
        if (fileName == null) fileName = "sheet.xlsx";

        String lower = fileName.toLowerCase(Locale.ROOT);
        isCsv = lower.endsWith(".csv");
        isLegacyXls = lower.endsWith(".xls");

        binding.toolbarExcel.setTitle(fileName);
        setupButtons();
        loadWorkbook();
    }

    private void setupButtons() {
        binding.btnAddExcelRow.setOnClickListener(v -> {
            if (sheets.isEmpty()) return;
            XlsxWorkbook.SheetData sheet = sheets.get(currentSheetIndex);
            int cols = sheet.rows.isEmpty() ? 3 : Math.max(1, sheet.rows.get(0).size());
            List<String> newRow = new ArrayList<>();
            for (int c = 0; c < cols; c++) newRow.add("");
            sheet.rows.add(newRow);
            renderCurrentSheet();
        });

        binding.btnExcelSaveOriginal.setOnClickListener(v -> saveWorkbook(true));
        binding.btnExcelSaveCopy.setOnClickListener(v -> saveWorkbook(false));
    }

    private void loadWorkbook() {
        if (isLegacyXls) {
            binding.progressExcel.setVisibility(View.GONE);
            binding.tvExcelHint.setText("Legacy binary .xls is not directly editable; please convert to .xlsx or open externally.");
            return;
        }

        binding.progressExcel.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            try {
                List<XlsxWorkbook.SheetData> loaded = new ArrayList<>();
                try (InputStream in = filesRepo.openInput(filePath, fileUri)) {
                    if (isCsv) {
                        loaded.add(XlsxWorkbook.readCsv(in, "CSV"));
                    } else {
                        loaded.addAll(XlsxWorkbook.readXlsx(in));
                    }
                }
                runOnUiThread(() -> {
                    sheets.clear();
                    sheets.addAll(loaded);
                    binding.progressExcel.setVisibility(View.GONE);
                    populateSheetChips();
                    renderCurrentSheet();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.progressExcel.setVisibility(View.GONE);
                    binding.tvExcelHint.setText("Failed to open spreadsheet: " + e.getMessage());
                });
            }
        });
    }

    private void populateSheetChips() {
        binding.chipGroupSheets.removeAllViews();
        for (int i = 0; i < sheets.size(); i++) {
            final int idx = i;
            Chip chip = new Chip(this);
            chip.setText(sheets.get(i).name);
            chip.setCheckable(true);
            chip.setChecked(i == currentSheetIndex);
            chip.setOnClickListener(v -> {
                currentSheetIndex = idx;
                renderCurrentSheet();
            });
            binding.chipGroupSheets.addView(chip);
        }
    }

    private void renderCurrentSheet() {
        binding.tableExcel.removeAllViews();
        if (sheets.isEmpty() || currentSheetIndex >= sheets.size()) return;
        XlsxWorkbook.SheetData sheet = sheets.get(currentSheetIndex);

        int maxRowsToShow = Math.min(sheet.rows.size(), 250);
        for (int r = 0; r < maxRowsToShow; r++) {
            TableRow tr = new TableRow(this);
            List<String> row = sheet.rows.get(r);
            final int rowIdx = r;
            for (int c = 0; c < row.size(); c++) {
                final int colIdx = c;
                TextView tv = new TextView(this);
                String val = row.get(c) != null ? row.get(c) : "";
                tv.setText(val.isEmpty() ? " " : val);
                tv.setMinWidth(140);
                tv.setPadding(18, 14, 18, 14);
                tv.setTextSize(13f);
                tv.setTextColor(Color.BLACK);
                tv.setBackgroundColor(r == 0 ? Color.rgb(227, 242, 253) : (r % 2 == 0 ? Color.WHITE : Color.rgb(248, 250, 252)));

                TableRow.LayoutParams lp = new TableRow.LayoutParams(
                        TableRow.LayoutParams.WRAP_CONTENT, TableRow.LayoutParams.WRAP_CONTENT);
                lp.setMargins(1, 1, 1, 1);
                tv.setLayoutParams(lp);

                tv.setOnClickListener(v -> showCellEditDialog(rowIdx, colIdx, tv));
                tr.addView(tv);
            }
            binding.tableExcel.addView(tr);
        }
        binding.tvExcelHint.setText("Showing " + maxRowsToShow + " of " + sheet.rows.size()
                + " rows • Tap any cell to edit.");
    }

    private void showCellEditDialog(int rowIdx, int colIdx, TextView cellView) {
        XlsxWorkbook.SheetData sheet = sheets.get(currentSheetIndex);
        String current = sheet.rows.get(rowIdx).get(colIdx);
        EditText input = new EditText(this);
        input.setText(current);
        input.setSelection(current != null ? current.length() : 0);

        String cellLabel = XlsxWorkbook.toColumnName(colIdx) + (rowIdx + 1);
        new AlertDialog.Builder(this)
                .setTitle("Edit Cell " + cellLabel)
                .setView(input)
                .setPositiveButton("Update", (d, w) -> {
                    String next = input.getText().toString();
                    sheet.rows.get(rowIdx).set(colIdx, next);
                    cellView.setText(next.isEmpty() ? " " : next);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void saveWorkbook(boolean overwriteOriginal) {
        if (sheets.isEmpty()) return;
        binding.progressExcel.setVisibility(View.VISIBLE);
        binding.btnExcelSaveOriginal.setEnabled(false);
        binding.btnExcelSaveCopy.setEnabled(false);

        worker.execute(() -> {
            try {
                if (overwriteOriginal) {
                    try (OutputStream out = filesRepo.openOutputForOverwrite(filePath, fileUri)) {
                        if (isCsv) {
                            XlsxWorkbook.writeCsv(out, sheets.get(0));
                        } else {
                            XlsxWorkbook.writeXlsx(out, sheets);
                        }
                    }
                    runOnUiThread(() -> {
                        finishSaveUi("Saved changes to original file!");
                    });
                } else {
                    String copyName = DeviceFilesRepository.insertCopySuffix(fileName, "_copy");
                    File outFile = filesRepo.createCopyTarget(filePath, copyName);
                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        if (isCsv) {
                            XlsxWorkbook.writeCsv(fos, sheets.get(0));
                        } else {
                            XlsxWorkbook.writeXlsx(fos, sheets);
                        }
                    }
                    String mime = isCsv
                            ? "text/csv"
                            : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
                    scanRepo.saveFileToDownloads(outFile, mime);
                    runOnUiThread(() -> finishSaveUi("Saved copy: " + outFile.getName()));
                }
            } catch (Exception e) {
                runOnUiThread(() -> finishSaveUi("Save failed: " + e.getMessage()));
            }
        });
    }

    private void finishSaveUi(String msg) {
        binding.progressExcel.setVisibility(View.GONE);
        binding.btnExcelSaveOriginal.setEnabled(true);
        binding.btnExcelSaveCopy.setEnabled(true);
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdown();
    }
}
