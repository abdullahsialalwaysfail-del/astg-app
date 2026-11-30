package com.astg.next;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A channel page: avatar, name, subscribe button and its videos. */
public class ChannelActivity extends AppCompatActivity {
    public static final String EXTRA_URL = "url";
    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_AVATAR = "avatar";

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private ProgressBar progress;
    private TextView message;
    private MaterialButton btnSubscribe;
    private VideoAdapter adapter;
    private ChannelEntry channel;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_channel);

        final View root = findViewById(R.id.root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            final Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return windowInsets;
        });

        progress = findViewById(R.id.progress);
        message = findViewById(R.id.message);
        btnSubscribe = findViewById(R.id.btnSubscribe);
        final TextView name = findViewById(R.id.channelTitle);
        final ImageView avatar = findViewById(R.id.channelAvatar);
        final RecyclerView list = findViewById(R.id.list);

        final String url = getIntent().getStringExtra(EXTRA_URL);
        final String givenName = getIntent().getStringExtra(EXTRA_NAME);
        final String givenAvatar = getIntent().getStringExtra(EXTRA_AVATAR);
        name.setText(givenName);
        Glide.with(avatar).load(givenAvatar).centerCrop().into(avatar);
        channel = new ChannelEntry(url, givenName, givenAvatar);
        updateSubscribeButton();
        btnSubscribe.setOnClickListener(v -> {
            final boolean now = Library.toggleSub(this, channel);
            updateSubscribeButton();
            Toast.makeText(this, now ? R.string.subscribed_toast : R.string.unsubscribed_toast,
                    Toast.LENGTH_SHORT).show();
        });

        adapter = new VideoAdapter(item -> {
            final Intent intent = new Intent(this, PlayerActivity.class);
            intent.putExtra(PlayerActivity.EXTRA_URL, item.url);
            intent.putExtra(PlayerActivity.EXTRA_TITLE, item.title);
            startActivity(intent);
        });
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);

        io.execute(() -> {
            try {
                final Engine.ChannelData data = Engine.channel(url);
                ui.post(() -> {
                    if (isDestroyed()) {
                        return;
                    }
                    channel = new ChannelEntry(data.url, data.name, data.avatar);
                    name.setText(data.name);
                    Glide.with(avatar).load(data.avatar).centerCrop().into(avatar);
                    adapter.setItems(data.videos);
                    progress.setVisibility(View.GONE);
                    if (data.videos.isEmpty()) {
                        message.setText(R.string.nothing_found);
                        message.setVisibility(View.VISIBLE);
                    }
                    updateSubscribeButton();
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    progress.setVisibility(View.GONE);
                    message.setText(getString(R.string.error_prefix,
                            String.valueOf(e.getMessage())));
                    message.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    private void updateSubscribeButton() {
        // the saved subscription is matched by the url we were opened with
        final String url = channel.url;
        btnSubscribe.setText(Library.isSubscribed(this, url)
                ? R.string.subscribed : R.string.subscribe);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }
}
