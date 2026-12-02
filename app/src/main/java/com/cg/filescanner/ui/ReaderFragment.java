package com.cg.filescanner.ui;

import android.Manifest;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.cg.filescanner.R;
import com.cg.filescanner.databinding.FragmentReaderBinding;
import com.cg.filescanner.model.DeviceFileItem;
import com.cg.filescanner.model.DeviceFileType;
import com.cg.filescanner.ui.adapter.DeviceFileListAdapter;
import com.cg.filescanner.util.DeviceFilesRepository;
import com.cg.filescanner.util.ScanStorageRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ReaderFragment extends Fragment {

    private FragmentReaderBinding binding;
    private DeviceFilesRepository filesRepository;
    private DeviceFileListAdapter adapter;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    private final List<DeviceFileItem> allDeviceFiles = new ArrayList<>();
    private DeviceFileType selectedTypeFilter = null; // null = All

    private final ActivityResultLauncher<String[]> legacyPermissionsLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                updatePermissionBanner();
                reloadDeviceFiles();
            });

    private final ActivityResultLauncher<Intent> manageAllFilesLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                updatePermissionBanner();
                reloadDeviceFiles();
            });

    private final ActivityResultLauncher<String[]> openExternalFileLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    openUriFile(uri);
                }
            });

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = FragmentReaderBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        filesRepository = new DeviceFilesRepository(requireContext());
        adapter = new DeviceFileListAdapter(this::openFileItem);

        binding.rvDeviceFiles.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvDeviceFiles.setAdapter(adapter);

        setupControls();
    }

    @Override
    public void onResume() {
        super.onResume();
        updatePermissionBanner();
        reloadDeviceFiles();
    }

    private void setupControls() {
        binding.btnGrantStorage.setOnClickListener(v -> requestStorageAccess());
        binding.btnRefreshDeviceFiles.setOnClickListener(v -> reloadDeviceFiles());

        binding.btnOpenExternalFile.setOnClickListener(v -> openExternalFileLauncher.launch(new String[]{
                "application/pdf",
                "text/plain",
                "text/csv",
                "application/msword",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.ms-excel",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-powerpoint",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        }));

        binding.chipGroupFileType.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chipTypePdf) selectedTypeFilter = DeviceFileType.PDF;
            else if (id == R.id.chipTypeTxt) selectedTypeFilter = DeviceFileType.TXT;
            else if (id == R.id.chipTypeWord) selectedTypeFilter = DeviceFileType.WORD;
            else if (id == R.id.chipTypeExcel) selectedTypeFilter = DeviceFileType.EXCEL;
            else if (id == R.id.chipTypePpt) selectedTypeFilter = DeviceFileType.PPT;
            else selectedTypeFilter = null;
            applyFilter();
        });

        binding.etSearchDeviceFiles.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilter();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    private void requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent intent = filesRepository.buildManageAllFilesIntent();
            if (intent != null) {
                manageAllFilesLauncher.launch(intent);
            }
        } else {
            legacyPermissionsLauncher.launch(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
            });
        }
    }

    private void updatePermissionBanner() {
        if (binding == null) return;
        binding.cardPermissionBanner.setVisibility(
                filesRepository.hasStoragePermission() ? View.GONE : View.VISIBLE);
    }

    private void reloadDeviceFiles() {
        if (binding == null) return;
        binding.progressDeviceFiles.setVisibility(View.VISIBLE);
        binding.tvFileCount.setText("Scanning device files...");

        ioExecutor.execute(() -> {
            List<DeviceFileItem> loaded = filesRepository.loadAllDeviceFiles();
            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                if (binding == null) return;
                allDeviceFiles.clear();
                allDeviceFiles.addAll(loaded);
                binding.progressDeviceFiles.setVisibility(View.GONE);
                applyFilter();
            });
        });
    }

    private void applyFilter() {
        if (binding == null) return;
        String query = binding.etSearchDeviceFiles.getText() != null
                ? binding.etSearchDeviceFiles.getText().toString().trim().toLowerCase(Locale.ROOT)
                : "";

        List<DeviceFileItem> filtered = new ArrayList<>();
        for (DeviceFileItem item : allDeviceFiles) {
            if (selectedTypeFilter != null && item.getType() != selectedTypeFilter) {
                continue;
            }
            if (!query.isEmpty() && !item.getName().toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }
            filtered.add(item);
        }

        adapter.submitList(filtered);
        binding.tvNoDeviceFiles.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        binding.tvFileCount.setText(filtered.size() + " file(s) loaded");
    }

    private void openUriFile(Uri uri) {
        try {
            requireContext().getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignored) {
        }
        String name = new ScanStorageRepository(requireContext()).getDisplayName(uri);
        DeviceFileType type = DeviceFileType.fromFileName(name);
        if (type == null) {
            Toast.makeText(requireContext(), "Unsupported file type: " + name, Toast.LENGTH_SHORT).show();
            return;
        }
        openFileItem(new DeviceFileItem(
                name,
                null,
                uri.toString(),
                0L,
                System.currentTimeMillis(),
                type,
                DeviceFilesRepository.guessMimeType(name)));
    }

    private void openFileItem(DeviceFileItem item) {
        Class<?> target;
        switch (item.getType()) {
            case PDF:
                target = PdfViewerAnnotatorActivity.class;
                break;
            case EXCEL:
                target = ExcelEditorActivity.class;
                break;
            case PPT:
                target = PptViewerActivity.class;
                break;
            case TXT:
            case WORD:
            default:
                target = TextWordEditorActivity.class;
                break;
        }

        Intent intent = new Intent(requireContext(), target);
        intent.putExtra("file_name", item.getName());
        intent.putExtra("file_path", item.getPath());
        intent.putExtra("file_uri", item.getUriString());
        intent.putExtra("file_mime", item.getMimeType());
        startActivity(intent);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        ioExecutor.shutdown();
    }
}
