package com.cg.filescanner.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.cg.filescanner.databinding.ActivityPptViewerBinding;
import com.cg.filescanner.engine.PptxReader;
import com.cg.filescanner.util.DeviceFilesRepository;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PptViewerActivity extends AppCompatActivity {

    private ActivityPptViewerBinding binding;
    private DeviceFilesRepository filesRepo;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private String fileName;
    private String filePath;
    private String fileUri;
    private String fileMime;

    private final List<PptxReader.SlideData> slides = new ArrayList<>();
    private int currentSlideIndex = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityPptViewerBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbarPpt.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbarPpt.setNavigationOnClickListener(v -> finish());

        filesRepo = new DeviceFilesRepository(this);
        fileName = getIntent().getStringExtra("file_name");
        filePath = getIntent().getStringExtra("file_path");
        fileUri = getIntent().getStringExtra("file_uri");
        fileMime = getIntent().getStringExtra("file_mime");
        if (fileName == null) fileName = "presentation.pptx";
        binding.toolbarPpt.setTitle(fileName);

        binding.btnPptPrev.setOnClickListener(v -> showSlide(currentSlideIndex - 1));
        binding.btnPptNext.setOnClickListener(v -> showSlide(currentSlideIndex + 1));
        binding.btnPptOpenExternal.setOnClickListener(v -> {
            Intent openIntent = filesRepo.buildOpenExternalIntent(filePath, fileUri, fileMime);
            if (openIntent != null) startActivity(openIntent);
        });

        loadPresentation();
    }

    private void loadPresentation() {
        if (fileName.toLowerCase(Locale.ROOT).endsWith(".ppt")) {
            binding.progressPpt.setVisibility(View.GONE);
            binding.tvSlideHeader.setText("Legacy .ppt file");
            binding.tvSlideText.setText("Binary .ppt presentations can be viewed using an external viewer. Tap External below.");
            return;
        }

        binding.progressPpt.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            try {
                List<PptxReader.SlideData> loaded;
                try (InputStream in = filesRepo.openInput(filePath, fileUri)) {
                    loaded = PptxReader.readSlides(in);
                }
                runOnUiThread(() -> {
                    binding.progressPpt.setVisibility(View.GONE);
                    slides.clear();
                    slides.addAll(loaded);
                    showSlide(0);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    binding.progressPpt.setVisibility(View.GONE);
                    Toast.makeText(this, "Failed to open PPTX: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void showSlide(int index) {
        if (slides.isEmpty() || index < 0 || index >= slides.size()) {
            return;
        }
        currentSlideIndex = index;
        PptxReader.SlideData slide = slides.get(index);

        binding.tvPptCounter.setText("Slide " + (index + 1) + " / " + slides.size());
        binding.btnPptPrev.setEnabled(index > 0);
        binding.btnPptNext.setEnabled(index < slides.size() - 1);

        binding.tvSlideHeader.setText("Slide " + slide.slideNumber);
        binding.tvSlideText.setText(slide.text.isEmpty() ? "(No text on this slide)" : slide.text);

        binding.layoutSlideImages.removeAllViews();
        for (byte[] imgBytes : slide.images) {
            Bitmap bmp = BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.length);
            if (bmp != null) {
                ImageView iv = new ImageView(this);
                iv.setAdjustViewBounds(true);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = 16;
                iv.setLayoutParams(lp);
                iv.setImageBitmap(bmp);
                binding.layoutSlideImages.addView(iv);
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        worker.shutdown();
    }
}
