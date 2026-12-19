package com.cg.filescanner.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;

import com.cg.filescanner.databinding.ActivityMainBinding;
import com.cg.filescanner.engine.LocalDocumentAiEngine;
import com.cg.filescanner.util.VoiceCommandHelper;
import com.google.android.material.tabs.TabLayoutMediator;

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;
    private VoiceCommandHelper voiceHelper;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.viewPager.setAdapter(new FragmentStateAdapter(this) {
            @NonNull
            @Override
            public Fragment createFragment(int position) {
                return position == 0 ? new ReaderFragment() : new ScannerFragment();
            }

            @Override
            public int getItemCount() {
                return 2;
            }
        });

        new TabLayoutMediator(binding.tabLayout, binding.viewPager, (tab, position) -> {
            tab.setText(position == 0 ? "Reader" : "Scanner");
        }).attach();

        voiceHelper = new VoiceCommandHelper(this, this::handleVoiceCommand);
        voiceHelper.attachMicFab();
    }

    private void handleVoiceCommand(String cmd) {
        LocalDocumentAiEngine.recordActionUsage(this, cmd);
        if (cmd.contains("id") || cmd.contains("card")) {
            Intent i = new Intent(this, CameraScanActivity.class);
            i.putExtra(CameraScanActivity.EXTRA_SCAN_MODE, CameraScanActivity.MODE_ID_CARD);
            startActivity(i);
        } else if (cmd.contains("scan") || cmd.contains("camera")) {
            Intent i = new Intent(this, CameraScanActivity.class);
            i.putExtra(CameraScanActivity.EXTRA_SCAN_MODE, CameraScanActivity.MODE_DOCUMENT);
            startActivity(i);
        } else if (cmd.contains("compress") || cmd.contains("dpi") || cmd.contains("reduce")) {
            startActivity(new Intent(this, CompressFileActivity.class));
        } else if (cmd.contains("reader") || cmd.contains("file") || cmd.contains("pdf")) {
            binding.viewPager.setCurrentItem(0, true);
        } else if (cmd.contains("scanner") || cmd.contains("home")) {
            binding.viewPager.setCurrentItem(1, true);
        } else {
            Toast.makeText(this, "Heard: \"" + cmd + "\" (try: scan, id card, compress, reader)", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (voiceHelper != null) {
            voiceHelper.destroy();
        }
    }
}
