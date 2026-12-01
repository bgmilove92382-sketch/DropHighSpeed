package com.ninjamaxyt.drophighspeed;

import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.VideoView;
import androidx.appcompat.app.AppCompatActivity;

public class ViewerActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_viewer);

        TextView btnBack = findViewById(R.id.btnViewerBack);
        TextView tvTitle = findViewById(R.id.tvViewerTitle);
        ImageView ivPhoto = findViewById(R.id.ivFullPhoto);
        VideoView vvVideo = findViewById(R.id.vvFullVideo);

        btnBack.setOnClickListener(v -> finish());

        String uriStr = getIntent().getStringExtra("URI");
        String title = getIntent().getStringExtra("TITLE");
        boolean isVideo = getIntent().getBooleanExtra("IS_VIDEO", false);

        if (title != null) tvTitle.setText(title);
        if (uriStr == null) return;

        Uri uri = Uri.parse(uriStr);
        if (isVideo) {
            vvVideo.setVisibility(View.VISIBLE);
            MediaController controller = new MediaController(this);
            controller.setAnchorView(vvVideo);
            vvVideo.setMediaController(controller);
            vvVideo.setVideoURI(uri);
            vvVideo.start();
        } else {
            ivPhoto.setVisibility(View.VISIBLE);
            ivPhoto.setImageURI(uri);
        }
    }
}
