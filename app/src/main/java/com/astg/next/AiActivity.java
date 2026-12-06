package com.astg.next;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import com.astg.next.ai.Cue;
import com.astg.next.ai.VideoBrain;
import com.google.android.material.button.MaterialButton;

import org.schabi.newpipe.extractor.stream.StreamInfo;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** AI Video Brain: summary, chapters, questions and learning tools from the video's subtitles. */
public class AiActivity extends AppCompatActivity {
    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_SEEK_MS = "seek_ms";

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private LinearLayout content;
    private NestedScrollView scroll;
    private View loading;
    private TextView status;
    private View askBar;
    private EditText askInput;
    private TextView header;
    private MaterialButton langButton;

    private VideoBrain brain;
    private String lang;
    private int tab = R.id.tabSummary;
    private int score;
    private int answered;
    private boolean working;
    private String source = "";
    private boolean fromDescription;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ai);
        lang = AstgSettings.aiLang(this);

        final View root = findViewById(R.id.root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            final Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return windowInsets;
        });

        content = findViewById(R.id.aiContent);
        scroll = findViewById(R.id.aiScroll);
        loading = findViewById(R.id.aiLoading);
        status = findViewById(R.id.aiStatus);
        askBar = findViewById(R.id.askBar);
        askInput = findViewById(R.id.askInput);
        header = findViewById(R.id.aiHeader);
        langButton = findViewById(R.id.btnAiLang);
        ((TextView) findViewById(R.id.aiVideoTitle)).setText(getIntent().getStringExtra(EXTRA_TITLE));

        final com.google.android.material.button.MaterialButtonToggleGroup tabs =
                findViewById(R.id.aiTabs);
        tabs.check(R.id.tabSummary);
        tabs.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) {
                tab = checkedId;
                render();
            }
        });
        langButton.setOnClickListener(v -> {
            lang = AiStrings.next(lang);
            AstgSettings.setAiLang(this, lang);
            applyLabels();
            render();
        });
        askInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendQuestion();
                return true;
            }
            return false;
        });
        findViewById(R.id.askSend).setOnClickListener(v -> sendQuestion());

        applyLabels();
        loading.setOnClickListener(v -> {
            if (brain == null && !working) {
                startLoad();
            }
        });
        startLoad();
    }

    /** Reads the video's text and builds the AI index (can be retried by tapping the message). */
    private void startLoad() {
        working = true;
        findViewById(R.id.aiProgress).setVisibility(View.VISIBLE);
        loading.setVisibility(View.VISIBLE);
        status.setText(AiStrings.get("analyzing", lang));
        io.execute(() -> {
            try {
                final StreamInfo info = Engine.load(getIntent().getStringExtra(EXTRA_URL));
                final TranscriptRepository.Result found = TranscriptRepository.load(this, info);
                final VideoBrain built = new VideoBrain(found.cues);
                ui.post(() -> {
                    working = false;
                    brain = built;
                    source = found.source;
                    fromDescription = found.fromDescription;
                    loading.setVisibility(View.GONE);
                    render();
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    working = false;
                    showMessage((e instanceof TranscriptRepository.NoTranscriptException
                            ? AiStrings.get("no_transcript", lang)
                            : getString(R.string.error_prefix, String.valueOf(e.getMessage())))
                            + "\n\n" + AiStrings.get("retry", lang));
                });
            }
        });
    }

    private void showMessage(final String text) {
        status.setText(text);
        findViewById(R.id.aiProgress).setVisibility(View.GONE);
        loading.setVisibility(View.VISIBLE);
    }

    private void applyLabels() {
        header.setText(AiStrings.get("title", lang));
        langButton.setText(AiStrings.label(lang));
        ((android.widget.Button) findViewById(R.id.tabSummary)).setText(AiStrings.get("summary", lang));
        ((android.widget.Button) findViewById(R.id.tabChapters)).setText(AiStrings.get("chapters", lang));
        ((android.widget.Button) findViewById(R.id.tabAsk)).setText(AiStrings.get("ask", lang));
        ((android.widget.Button) findViewById(R.id.tabLearn)).setText(AiStrings.get("learn", lang));
        askInput.setHint(AiStrings.get("ask_hint", lang));
    }

    // ---------- rendering ----------

    private void render() {
        if (brain == null) {
            return;
        }
        content.removeAllViews();
        askBar.setVisibility(tab == R.id.tabAsk ? View.VISIBLE : View.GONE);
        if (tab == R.id.tabSummary) {
            renderSummary();
        } else if (tab == R.id.tabChapters) {
            renderChapters();
        } else if (tab == R.id.tabAsk) {
            addCard("", AiStrings.get("ask", lang), AiStrings.get("ask_info", lang), -1, null);
        } else {
            renderLearn();
        }
        scroll.scrollTo(0, 0);
    }

    private void renderSummary() {
        addCard("", AiStrings.get("source", lang) + ": " + source,
                fromDescription ? AiStrings.get("source_description", lang) : "", -1, null);
        final List<String> keywords = brain.keywords(8);
        if (!keywords.isEmpty()) {
            addCard("", AiStrings.get("keywords", lang), String.join(" \u2022 ", keywords), -1, null);
        }
        final List<VideoBrain.Passage> points = brain.summary(6);
        if (points.isEmpty()) {
            addCard("", AiStrings.get("summary", lang), AiStrings.get("nothing", lang), -1, null);
        }
        for (final VideoBrain.Passage p : points) {
            addCard(Fmt.duration(p.startMs / 1000), AiStrings.get("key_points", lang), p.text,
                    p.startMs, null);
        }
        addCard("", "", AiStrings.get("about_ai", lang), -1, null);
    }

    private void renderChapters() {
        final List<VideoBrain.Chapter> chapters = brain.chapters(8);
        for (final VideoBrain.Chapter c : chapters) {
            final StringBuilder body = new StringBuilder(c.firstLine);
            addCard(Fmt.duration(c.startMs / 1000), c.title, body.toString(), c.startMs, null);
        }
    }

    private void renderLearn() {
        score = 0;
        answered = 0;
        for (final VideoBrain.Chapter c : brain.chapters(6)) {
            final StringBuilder body = new StringBuilder();
            for (final VideoBrain.Passage p : c.points) {
                if (body.length() > 0) {
                    body.append("\n");
                }
                body.append("\u2022 ").append(p.text);
            }
            if (body.length() > 0) {
                addCard(Fmt.duration(c.startMs / 1000), AiStrings.get("notes", lang) + ": "
                        + c.title, body.toString(), c.startMs, null);
            }
        }
        final List<VideoBrain.Quiz> quiz = brain.quiz(5);
        for (final VideoBrain.Quiz q : quiz) {
            addQuizCard(q, quiz.size());
        }
    }

    private void sendQuestion() {
        final String q = askInput.getText().toString().trim();
        if (q.isEmpty() || brain == null) {
            return;
        }
        askInput.setText("");
        addCard("", AiStrings.get("you", lang), q, -1, null);
        final List<VideoBrain.Passage> answers = brain.ask(q, 3);
        if (answers.isEmpty()) {
            addCard("", AiStrings.get("ask", lang), AiStrings.get("nothing", lang), -1, null);
        }
        for (final VideoBrain.Passage p : answers) {
            addCard(Fmt.duration(p.startMs / 1000), AiStrings.get("relevant", lang), p.text,
                    p.startMs, null);
        }
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    // ---------- cards ----------

    private View addCard(final String time, final String title, final String body,
                         final long jumpMs, final View extra) {
        final View card = LayoutInflater.from(this).inflate(R.layout.item_ai_card, content, false);
        ((TextView) card.findViewById(R.id.aiTime)).setText(time);
        ((TextView) card.findViewById(R.id.aiTitle)).setText(title);
        ((TextView) card.findViewById(R.id.aiBody)).setText(body);
        if (title.isEmpty()) {
            card.findViewById(R.id.aiTitle).setVisibility(View.GONE);
        }
        if (time.isEmpty()) {
            card.findViewById(R.id.aiTime).setVisibility(View.GONE);
        }
        if (extra != null) {
            ((LinearLayout) card.findViewById(R.id.aiExtra)).addView(extra);
        }
        if (jumpMs >= 0) {
            final MaterialButton jump = card.findViewById(R.id.aiJump);
            jump.setText(AiStrings.get("jump", lang));
            jump.setVisibility(View.VISIBLE);
            jump.setOnClickListener(v -> {
                final Intent result = new Intent().putExtra(EXTRA_SEEK_MS, jumpMs);
                setResult(RESULT_OK, result);
                finish();
            });
        }
        content.addView(card);
        return card;
    }

    private void addQuizCard(final VideoBrain.Quiz q, final int total) {
        final LinearLayout options = new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);
        final TextView result = new TextView(this);
        result.setTextColor(0xFFFFFFFF);
        result.setPadding(0, 12, 0, 0);
        final MaterialButton[] buttons = new MaterialButton[q.options.size()];
        final boolean[] done = {false};
        for (int i = 0; i < q.options.size(); i++) {
            final int index = i;
            final MaterialButton b = new MaterialButton(this, null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            b.setText(q.options.get(i));
            b.setAllCaps(false);
            b.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = 8;
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                if (done[0]) {
                    return;
                }
                done[0] = true;
                answered++;
                final boolean right = index == q.answerIndex;
                if (right) {
                    score++;
                }
                buttons[q.answerIndex].setBackgroundTintList(
                        ColorStateList.valueOf(0xFF2E7D32));
                if (!right) {
                    b.setBackgroundTintList(ColorStateList.valueOf(0xFFC62828));
                }
                result.setText(AiStrings.get("score", lang) + ": " + score + "/" + answered
                        + "  (" + total + ")  \u2022  " + Fmt.duration(q.startMs / 1000));
            });
            buttons[i] = b;
            options.addView(b);
        }
        options.addView(result);
        addCard(Fmt.duration(q.startMs / 1000), AiStrings.get("quiz", lang), q.question,
                q.startMs, options);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }
}
