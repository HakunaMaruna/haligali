package com.haligali.messenger.ui;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.haligali.messenger.R;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * <b>Стена</b> — news from ALL channels in one feed, which the user is
 * subscribed to. NOT just chats. (Demo data; production: aggregate channel
 * posts, e.g. XEP-0060 PubSub + MAM, filtered by subscriptions, sorted by time.)
 */
public class WallActivity extends AppCompatActivity {

    public static class WallPost {
        public String source; public String text; public long time;
        public WallPost(String s, String t, long time) { source=s; text=t; this.time=time; }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        com.haligali.messenger.util.DiagLog.i("NAV", "WallActivity onCreate");
        if (com.haligali.messenger.BuildConfig.DEBUG) {
            android.widget.Toast.makeText(this, "DEBUG: открылась Стена", android.widget.Toast.LENGTH_SHORT).show();
        }
        setContentView(R.layout.activity_wall);

        ListView list = findViewById(R.id.list);
        WallAdapter adapter = new WallAdapter(this);
        adapter.addAll(sampleFeed()); // subscribed channels
        list.setAdapter(adapter);
        findViewById(R.id.back).setOnClickListener(v -> finish());

        BottomIsland.attach(this, BottomIsland.TAB_WALL);
    }

    private List<WallPost> sampleFeed() {
        long now = System.currentTimeMillis();
        List<WallPost> l = new ArrayList<>();
        l.add(new WallPost("@haligali_news", "HaliGali: добавили островок-навигацию и мультишоп.", now - 60_000));
        l.add(new WallPost("@tech_channel", "ChatKit + XMPP + OMEMO: что нового в мессенджере.", now - 300_000));
        l.add(new WallPost("@market_channel", "HaliGali Маркет: скидки на наушники в витрине.", now - 600_000));
        l.add(new WallPost("@shop_fashion", "StyleShop: новая коллекция.", now - 1_200_000));
        return l;
    }

    class WallAdapter extends ArrayAdapter<WallPost> {
        private final SimpleDateFormat fmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
        WallAdapter(Context ctx) { super(ctx, 0); }
        @Override public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) convertView = LayoutInflater.from(getContext()).inflate(R.layout.item_wall, parent, false);
            WallPost p = getItem(position);
            ((TextView) convertView.findViewById(R.id.source)).setText(p.source);
            ((TextView) convertView.findViewById(R.id.text)).setText(p.text);
            ((TextView) convertView.findViewById(R.id.time)).setText(fmt.format(new Date(p.time)));
            return convertView;
        }
    }

    @Override protected void onResume() {
        super.onResume();
        BottomIsland.updateBadges(this);
    }
}
