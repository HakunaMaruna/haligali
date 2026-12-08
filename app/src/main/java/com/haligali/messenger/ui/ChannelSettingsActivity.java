package com.haligali.messenger.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.haligali.messenger.R;
import com.haligali.messenger.XmppManager;
import com.haligali.messenger.data.ChatStore;
import com.haligali.messenger.util.AvatarStore;
import com.haligali.messenger.util.ChannelAddress;
import com.haligali.messenger.util.ChannelInviteLinks;
import com.haligali.messenger.util.ChannelSettings;
import com.haligali.messenger.util.DiagLog;
import com.haligali.messenger.util.FriendsStore;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Owner/admin screen for an XMPP MUC channel: photo, description, invitations
 * and per-channel OMEMO. The room itself enforces permissions; this screen is
 * the UI entry point and keeps a local copy of the metadata.
 */
public class ChannelSettingsActivity extends AppCompatActivity {
    public static final String EXTRA_JID = "jid";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_INVITE = "invite";

    private String roomJid;
    private String title;
    private XmppManager xmpp;

    private ImageView avatarPhoto;
    private TextView avatarLetter;
    private EditText channelNameField;
    private EditText descriptionField;
    private SwitchCompat omemoSwitch;
    private TextView memberCount;
    private LinearLayout memberList;

    // Roles / privacy / admins (channel one-way publishing).
    private TextView roleLabel;
    private LinearLayout adminList;
    private TextView addAdminButton;
    private View privacyCard;
    private SwitchCompat privateSwitch;
    private boolean bindingPrivate;

    // Public address (@username) and invite links with expiry / usage limit.
    private TextView channelUsername;
    private TextView channelPublicLink;
    private View inviteLinksCard;
    private LinearLayout inviteLinkList;

    // Stage 3: publication settings.
    private View signatureCard;
    private SwitchCompat signatureSwitch;
    private View protectedCard;
    private SwitchCompat protectedSwitch;
    private TextView autoDeleteLabel;

    private final ActivityResultLauncher<String> pickPhoto =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) savePhoto(uri);
            });

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_channel_settings);
        ChatStore.init(this);
        xmpp = XmppManager.get(this);

        roomJid = getIntent().getStringExtra(EXTRA_JID);
        title = getIntent().getStringExtra(EXTRA_TITLE);
        if (roomJid == null) roomJid = "";
        if (title == null || title.isEmpty()) title = XmppManager.displayName(roomJid);

        findViewById(R.id.back).setOnClickListener(v -> finish());

        avatarPhoto = findViewById(R.id.avatarPhoto);
        avatarLetter = findViewById(R.id.avatar);
        descriptionField = findViewById(R.id.channelDescription);
        omemoSwitch = findViewById(R.id.omemoSwitch);
        memberCount = findViewById(R.id.memberCount);
        memberList = findViewById(R.id.memberList);

        channelNameField = findViewById(R.id.channelName);
        if (channelNameField != null) channelNameField.setText(title);
        ((TextView) findViewById(R.id.channelJid)).setText(roomJid);

        findViewById(R.id.changePhoto).setOnClickListener(v -> pickPhoto.launch("image/*"));

        descriptionField.setText(ChannelSettings.description(this, roomJid));
        findViewById(R.id.saveDescription).setOnClickListener(v -> saveDescription());
        bindFormatBar();

        omemoSwitch.setChecked(ChannelSettings.encrypted(this, roomJid));
        omemoSwitch.setOnCheckedChangeListener((btn, checked) -> setEncryption(checked));

        findViewById(R.id.inviteButton).setOnClickListener(v -> showInviteDialog());

        roleLabel = findViewById(R.id.channelRoleLabel);
        adminList = findViewById(R.id.adminList);
        addAdminButton = findViewById(R.id.addAdminButton);
        privacyCard = findViewById(R.id.privacyCard);
        privateSwitch = findViewById(R.id.privateSwitch);
        // Show owner/admin cards by default until role is known, so a failed
        // affiliation lookup does not hide channel settings from the real owner.
        if (privacyCard != null) privacyCard.setVisibility(View.VISIBLE);
        if (inviteLinksCard != null) inviteLinksCard.setVisibility(View.VISIBLE);
        if (signatureCard != null) signatureCard.setVisibility(View.VISIBLE);
        if (protectedCard != null) protectedCard.setVisibility(View.VISIBLE);
        if (addAdminButton != null) addAdminButton.setVisibility(View.VISIBLE);
        privateSwitch.setChecked(ChannelSettings.inviteOnly(this, roomJid));
        privateSwitch.setOnCheckedChangeListener((btn, checked) -> {
            if (bindingPrivate) return;
            applyPrivacy(checked);
        });
        addAdminButton.setOnClickListener(v -> showAddAdminDialog());

        channelUsername = findViewById(R.id.channelUsername);
        channelPublicLink = findViewById(R.id.channelPublicLink);
        inviteLinksCard = findViewById(R.id.inviteLinksCard);
        inviteLinkList = findViewById(R.id.inviteLinkList);
        if (inviteLinksCard != null) inviteLinksCard.setVisibility(View.VISIBLE);
        bindAddress();

        signatureCard = findViewById(R.id.signatureCard);
        signatureSwitch = findViewById(R.id.signatureSwitch);
        protectedCard = findViewById(R.id.protectedCard);
        protectedSwitch = findViewById(R.id.protectedSwitch);
        autoDeleteLabel = findViewById(R.id.autoDeleteLabel);
        if (signatureSwitch != null) {
            signatureSwitch.setChecked(ChannelSettings.signatureEnabled(this, roomJid));
            signatureSwitch.setOnCheckedChangeListener((btn, checked) ->
                    ChannelSettings.setSignatureEnabled(this, roomJid, checked));
        }
        if (protectedSwitch != null) {
            protectedSwitch.setChecked(ChannelSettings.protectedChannel(this, roomJid));
            protectedSwitch.setOnCheckedChangeListener((btn, checked) ->
                    ChannelSettings.setProtectedChannel(this, roomJid, checked));
        }
        bindAutoDelete();
        if (autoDeleteLabel != null) autoDeleteLabel.setOnClickListener(v -> showAutoDeleteDialog());
        findViewById(R.id.copyPublicLink).setOnClickListener(
                v -> copyText(ChannelAddress.publicLink(roomJid)));
        findViewById(R.id.createInviteLink).setOnClickListener(v -> showCreateLinkDialog());
        renderInviteLinks();

        applyRoleUi();

        bindAvatar();
        loadMembers();

        if (getIntent().getBooleanExtra(EXTRA_INVITE, false)) {
            findViewById(R.id.channelRoot).post(this::showInviteDialog);
        }
    }

    private void bindAvatar() {
        Bitmap bmp = AvatarStore.load(this, roomJid);
        if (bmp != null) {
            avatarPhoto.setImageBitmap(bmp);
            avatarPhoto.setVisibility(View.VISIBLE);
            avatarLetter.setVisibility(View.GONE);
        } else {
            avatarPhoto.setVisibility(View.GONE);
            avatarLetter.setVisibility(View.VISIBLE);
            String letter = XmppManager.displayName(title);
            avatarLetter.setText(letter.isEmpty() ? "?" : letter.substring(0, 1).toUpperCase(Locale.getDefault()));
        }
    }

    private void savePhoto(Uri uri) {
        new Thread(() -> {
            boolean ok = false;
            try {
                ok = storePhoto(uri);
            } catch (Throwable t) {
                DiagLog.w("CHANNEL", "photo save failed: " + t);
            }
            final boolean saved = ok;
            runOnUiThread(() -> {
                if (saved) {
                    bindAvatar();
                    Toast.makeText(this, R.string.channel_photo_saved, Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(this, R.string.channel_photo_failed, Toast.LENGTH_SHORT).show();
                }
            });
        }, "channel-photo").start();
    }

    /** Copy the picked image into the local avatar cache used by the chat list. */
    private boolean storePhoto(Uri uri) throws Exception {
        byte[] raw;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return false;
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[16 * 1024];
            int n;
            while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
            raw = buf.toByteArray();
        }
        Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length);
        if (bmp == null) return false;
        try {
            int rotation = 0;
            try {
                androidx.exifinterface.media.ExifInterface exif =
                        new androidx.exifinterface.media.ExifInterface(new java.io.ByteArrayInputStream(raw));
                int o = exif.getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, 1);
                if (o == 6) rotation = 90;
                else if (o == 3) rotation = 180;
                else if (o == 8) rotation = 270;
            } catch (Throwable ignored) {}
            if (rotation != 0) {
                Matrix m = new Matrix();
                m.postRotate(rotation);
                Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
                if (rotated != bmp) bmp.recycle();
                bmp = rotated;
            }
            int max = 512;
            int w = bmp.getWidth(), h = bmp.getHeight();
            if (w > max || h > max) {
                float k = Math.min((float) max / w, (float) max / h);
                Bitmap scaled = Bitmap.createScaledBitmap(bmp, Math.max(1, (int) (w * k)),
                        Math.max(1, (int) (h * k)), true);
                if (scaled != bmp) bmp.recycle();
                bmp = scaled;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)) return false;
            bmp.recycle();
            AvatarStore.save(this, roomJid, out.toByteArray());
            ChannelSettings.setAvatar(this, roomJid, roomJid);
            return true;
        } catch (Throwable t) {
            DiagLog.w("CHANNEL", "photo encode failed: " + t);
            return false;
        }
    }

    private void bindFormatBar() {
        View b = findViewById(R.id.fmtBold);
        if (b != null) b.setOnClickListener(v -> insertFormatTag("<b>", "</b>"));
        View i = findViewById(R.id.fmtItalic);
        if (i != null) i.setOnClickListener(v -> insertFormatTag("<i>", "</i>"));
        View c = findViewById(R.id.fmtCode);
        if (c != null) c.setOnClickListener(v -> insertFormatTag("<code>", "</code>"));
        View q = findViewById(R.id.fmtQuote);
        if (q != null) q.setOnClickListener(v -> insertFormatTag("<blockquote>", "</blockquote>"));
        View l = findViewById(R.id.fmtLink);
        if (l != null) l.setOnClickListener(v -> insertFormatTag("<a href=\"\">", "</a>"));
    }

    private void insertFormatTag(String open, String close) {
        if (descriptionField == null) return;
        int start = descriptionField.getSelectionStart();
        int end = descriptionField.getSelectionEnd();
        if (start < 0) start = descriptionField.getText().length();
        if (end < 0) end = start;
        int a = Math.min(start, end);
        int b = Math.max(start, end);
        String sel = "";
        try { sel = descriptionField.getText().toString().substring(a, b); } catch (Throwable ignored) {}
        String replacement = open + sel + close;
        try { descriptionField.getText().replace(a, b, replacement); } catch (Throwable ignored) {}
        int pos = a + open.length() + sel.length();
        try { descriptionField.setSelection(pos); } catch (Throwable ignored) {}
    }

    private void saveDescription() {
        String name = title;
        if (channelNameField != null) {
            name = channelNameField.getText().toString().trim();
            if (name.isEmpty()) name = title;
        }
        String desc = descriptionField.getText().toString().trim();
        desc = sanitizeDescription(desc);
        final String safeDesc = desc;
        final String safeName = name;
        title = safeName;
        ChannelSettings.setDescription(this, roomJid, safeDesc);
        Toast.makeText(this, R.string.channel_saved, Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try { xmpp.updateChannelInfo(roomJid, safeName, safeDesc); } catch (Throwable ignored) {}
        }, "channel-info").start();
    }

    /**
     * Allow only a small, safe subset of HTML in channel descriptions:
     * b, i, u, strong, em, code, blockquote, a (http/https href only), br, p.
     * Everything else is stripped; scripts and event handlers are removed.
     */
    private static String sanitizeDescription(String input) {
        if (input == null) return "";
        String s = input;
        // Drop dangerous blocks entirely.
        s = s.replaceAll("(?is)<script[^>]*>.*?</script>", "");
        s = s.replaceAll("(?is)<style[^>]*>.*?</style>", "");
        s = s.replaceAll("(?is)<iframe[^>]*>.*?</iframe>", "");
        s = s.replaceAll("(?is)<object[^>]*>.*?</object>", "");
        s = s.replaceAll("(?is)<embed[^>]*>", "");
        s = s.replaceAll("(?is)<form[^>]*>.*?</form>", "");
        // Remove any event handler attributes.
        s = s.replaceAll("(?i)\\s+on[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)", "");
        java.util.regex.Pattern tag = java.util.regex.Pattern.compile("(?is)<(/?)([a-z0-9]+)([^>]*)>");
        java.util.regex.Matcher m = tag.matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String slash = m.group(1);
            String name = m.group(2).toLowerCase(java.util.Locale.ROOT);
            String attrs = m.group(3);
            boolean allowed = name.equals("b") || name.equals("i") || name.equals("u")
                    || name.equals("strong") || name.equals("em") || name.equals("code")
                    || name.equals("blockquote") || name.equals("br") || name.equals("p")
                    || name.equals("ul") || name.equals("ol") || name.equals("li")
                    || name.equals("a");
            if (!allowed) {
                m.appendReplacement(out, "");
                continue;
            }
            String replacement;
            if (name.equals("a")) {
                String href = "";
                java.util.regex.Matcher hm = java.util.regex.Pattern
                        .compile("(?i)href\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))")
                        .matcher(attrs);
                if (hm.find()) {
                    String h = hm.group(2) != null ? hm.group(2)
                            : hm.group(3) != null ? hm.group(3) : hm.group(4);
                    if (h != null) {
                        h = h.trim();
                        String low = h.toLowerCase(java.util.Locale.ROOT);
                        if (low.startsWith("http://") || low.startsWith("https://")
                                || low.startsWith("mailto:")) {
                            href = " href=\"" + h.replace("\"", "") + "\"";
                        }
                    }
                }
                replacement = "<" + slash + "a" + href + ">";
            } else {
                replacement = "<" + slash + name + ">";
            }
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(replacement));
        }
        m.appendTail(out);
        // Strip any leftover javascript:/data: schemes in text.
        String result = out.toString();
        result = result.replaceAll("(?i)javascript:", "");
        result = result.replaceAll("(?i)data:text/html", "");
        return result.trim();
    }

    private void setEncryption(boolean enabled) {
        if (!enabled) {
            ChannelSettings.setEncrypted(this, roomJid, false);
            return;
        }
        omemoSwitch.setEnabled(false);
        new Thread(() -> {
            boolean ok = false;
            try { ok = xmpp.prepareChannelForOmemo(roomJid); } catch (Throwable t) {
                DiagLog.w("CHANNEL", "omemo enable failed: " + t);
            }
            final boolean ready = ok;
            runOnUiThread(() -> {
                omemoSwitch.setEnabled(true);
                if (ready) {
                    ChannelSettings.setEncrypted(this, roomJid, true);
                    Toast.makeText(this, R.string.channel_encryption_enabled, Toast.LENGTH_SHORT).show();
                } else {
                    omemoSwitch.setChecked(false);
                    Toast.makeText(this, R.string.channel_encryption_unavailable, Toast.LENGTH_LONG).show();
                }
            });
        }, "channel-omemo").start();
    }

    /**
     * Invite sheet: search field, friend list with round multi-select checkboxes, a
     * per-friend Invite button that turns into "Invited" + Cancel, and one
     * "Invite selected" action at the bottom.
     */
    private void showInviteDialog() {
        final List<String> friends = new ArrayList<>();
        for (String jid : FriendsStore.list(this)) {
            if (jid != null && !jid.trim().isEmpty() && !friends.contains(jid)) friends.add(jid);
        }

        final float density = getResources().getDisplayMetrics().density;
        final int popupWidth = Math.min((int) (340 * density),
                getResources().getDisplayMetrics().widthPixels - (int) (32 * density));
        View menu = getLayoutInflater().inflate(R.layout.dialog_channel_invite, null, false);
        final android.widget.PopupWindow popup = new android.widget.PopupWindow(
                menu, popupWidth, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        popup.setFocusable(true);
        popup.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        popup.setElevation((int) (density * 8));
        PopupKit.close(menu, popup::dismiss);

        final EditText search = menu.findViewById(R.id.inviteSearch);
        final LinearLayout list = menu.findViewById(R.id.inviteList);
        final TextView empty = menu.findViewById(R.id.inviteEmpty);
        final android.widget.ScrollView scroller = menu.findViewById(R.id.inviteScroll);
        final TextView inviteSelected = menu.findViewById(R.id.btnInvite);
        final java.util.Set<String> picked = new java.util.LinkedHashSet<>();
        final java.util.Set<String> invited = new java.util.LinkedHashSet<>();
        final java.util.Set<String> pending = new java.util.HashSet<>();

        final Runnable[] renderRef = new Runnable[1];
        renderRef[0] = () -> {
            list.removeAllViews();
            String q = search.getText().toString().trim().toLowerCase(Locale.getDefault());
            int shown = 0;
            for (String jid : friends) {
                String name = XmppManager.displayName(jid);
                if (name == null || name.trim().isEmpty()) name = jid;
                if (!q.isEmpty() && !name.toLowerCase(Locale.getDefault()).contains(q)
                        && !jid.toLowerCase(Locale.getDefault()).contains(q)) continue;
                View row = getLayoutInflater().inflate(R.layout.item_invite_friend, list, false);
                TextView avatar = row.findViewById(R.id.friendAvatar);
                avatar.setText(name.substring(0, 1).toUpperCase(Locale.getDefault()));
                ((TextView) row.findViewById(R.id.friendName)).setText(name);
                ((TextView) row.findViewById(R.id.friendJid)).setText(jid);

                final String friend = jid;
                final ImageView check = row.findViewById(R.id.friendCheck);
                final TextView inviteButton = row.findViewById(R.id.friendInvite);
                final TextView invitedLabel = row.findViewById(R.id.friendInvited);
                final TextView cancelInvite = row.findViewById(R.id.friendInviteCancel);

                final boolean isInvited = invited.contains(friend);
                final boolean isPending = pending.contains(friend);
                check.setVisibility(isInvited ? View.GONE : View.VISIBLE);
                check.setImageResource(picked.contains(friend)
                        ? R.drawable.ic_check_circle_on : R.drawable.ic_check_circle_off);
                inviteButton.setVisibility(isInvited ? View.GONE : View.VISIBLE);
                inviteButton.setText(isPending ? R.string.channel_invite_sending : R.string.channel_invite_action);
                inviteButton.setEnabled(!isPending);
                inviteButton.setAlpha(isPending ? 0.55f : 1f);
                invitedLabel.setVisibility(isInvited ? View.VISIBLE : View.GONE);
                cancelInvite.setVisibility(isInvited ? View.VISIBLE : View.GONE);

                // Tapping the row toggles the round multi-select checkbox.
                row.setOnClickListener(v -> {
                    if (invited.contains(friend)) return;
                    if (picked.contains(friend)) picked.remove(friend);
                    else picked.add(friend);
                    check.setImageResource(picked.contains(friend)
                            ? R.drawable.ic_check_circle_on : R.drawable.ic_check_circle_off);
                    updateInviteFooter(inviteSelected, picked.size());
                });
                inviteButton.setOnClickListener(v -> {
                    if (pending.contains(friend) || invited.contains(friend)) return;
                    pending.add(friend);
                    inviteButton.setText(R.string.channel_invite_sending);
                    inviteButton.setEnabled(false);
                    inviteButton.setAlpha(0.55f);
                    inviteOne(friend, ok -> {
                        pending.remove(friend);
                        if (ok) {
                            invited.add(friend);
                            picked.remove(friend);
                            inviteButton.setVisibility(View.GONE);
                            check.setVisibility(View.GONE);
                            check.setImageResource(R.drawable.ic_check_circle_off);
                            invitedLabel.setVisibility(View.VISIBLE);
                            cancelInvite.setVisibility(View.VISIBLE);
                            updateInviteFooter(inviteSelected, picked.size());
                            loadMembers();
                        } else {
                            inviteButton.setText(R.string.channel_invite_action);
                            inviteButton.setEnabled(true);
                            inviteButton.setAlpha(1f);
                            Toast.makeText(this, R.string.channel_invite_failed, Toast.LENGTH_SHORT).show();
                        }
                    });
                });
                cancelInvite.setOnClickListener(v -> {
                    invited.remove(friend);
                    invitedLabel.setVisibility(View.GONE);
                    cancelInvite.setVisibility(View.GONE);
                    check.setVisibility(View.VISIBLE);
                    inviteButton.setText(R.string.channel_invite_action);
                    inviteButton.setEnabled(true);
                    inviteButton.setAlpha(1f);
                    inviteButton.setVisibility(View.VISIBLE);
                });
                list.addView(row);
                shown++;
            }
            empty.setVisibility(shown == 0 ? View.VISIBLE : View.GONE);
            // Cap the list so a long friend list scrolls inside the sheet instead of
            // pushing the buttons off screen.
            android.view.ViewGroup.LayoutParams lp = scroller.getLayoutParams();
            lp.height = Math.min((int) (shown * 60 * density), (int) (300 * density));
            scroller.setLayoutParams(lp);
            scroller.setVisibility(shown == 0 ? View.GONE : View.VISIBLE);
            updateInviteFooter(inviteSelected, picked.size());
        };

        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) { renderRef[0].run(); }
        });
        menu.findViewById(R.id.btnCancel).setOnClickListener(v -> popup.dismiss());
        inviteSelected.setOnClickListener(v -> {
            if (picked.isEmpty()) {
                Toast.makeText(this, R.string.channel_invite_pick, Toast.LENGTH_SHORT).show();
                return;
            }
            final List<String> batch = new ArrayList<>(picked);
            inviteSelected.setEnabled(false);
            inviteSelected.setText(R.string.channel_invite_sending);
            new Thread(() -> {
                final List<String> sent = new ArrayList<>();
                for (String jid : batch) {
                    try { if (xmpp.inviteToChannel(roomJid, jid)) sent.add(jid); }
                    catch (Throwable t) { DiagLog.w("CHANNEL", "invite failed " + jid + ": " + t); }
                }
                runOnUiThread(() -> {
                    invited.addAll(sent);
                    picked.removeAll(sent);
                    renderRef[0].run();
                    Toast.makeText(this, getResources().getQuantityString(
                            R.plurals.channel_invites_sent, sent.size(), sent.size()), Toast.LENGTH_SHORT).show();
                    loadMembers();
                });
            }, "channel-invite").start();
        });

        renderRef[0].run();
        popup.showAtLocation(findViewById(R.id.channelRoot),
                android.view.Gravity.CENTER, 0, 0);
    }

    private void updateInviteFooter(TextView button, int selected) {
        if (button == null) return;
        if (selected > 0) {
            button.setText(getString(R.string.channel_invite_selected, selected));
            button.setEnabled(true);
            button.setAlpha(1f);
        } else {
            button.setText(R.string.channel_invite_action);
            button.setEnabled(false);
            button.setAlpha(0.5f);
        }
    }

    private interface InviteResult { void onResult(boolean ok); }

    private void inviteOne(String jid, InviteResult callback) {
        new Thread(() -> {
            boolean ok = false;
            try { ok = xmpp.inviteToChannel(roomJid, jid); }
            catch (Throwable t) { DiagLog.w("CHANNEL", "invite failed " + jid + ": " + t); }
            final boolean sent = ok;
            runOnUiThread(() -> callback.onResult(sent));
        }, "channel-invite-one").start();
    }

    /**
     * Channel roles come from the room: owner/admin publish, subscribers read.
     * The privacy switch and admin management are owner-only, so they are
     * hidden until the role is known.
     */
    private void applyRoleUi() {
        new Thread(() -> {
            try { xmpp.joinChannel(roomJid); } catch (Throwable ignored) {}
            String role = "";
            List<String> admins = new ArrayList<>();
            try { role = xmpp.channelRole(roomJid); } catch (Throwable ignored) {}
            try { admins = xmpp.channelAdmins(roomJid); } catch (Throwable ignored) {}
            final String r = role;
            final List<String> a = admins;
            runOnUiThread(() -> {
                // If the role lookup failed (empty/UNKNOWN), keep the settings
                // visible: the real owner must not lose access to channel settings
                // because an affiliation query was denied or the room was not joined.
                boolean unknown = r == null || r.trim().isEmpty() || "UNKNOWN".equals(r);
                boolean owner = "OWNER".equals(r) || unknown;
                boolean admin = owner || "ADMIN".equals(r) || unknown;
                if (roleLabel != null) {
                    roleLabel.setText(owner ? R.string.channel_role_owner
                            : admin ? R.string.channel_role_admin
                            : "SUBSCRIBER".equals(r) ? R.string.channel_role_subscriber
                            : R.string.channel_role_unknown);
                    roleLabel.setVisibility(View.VISIBLE);
                }
                if (privacyCard != null) {
                    privacyCard.setVisibility(owner ? View.VISIBLE : View.GONE);
                }
                if (addAdminButton != null) {
                    addAdminButton.setVisibility(owner ? View.VISIBLE : View.GONE);
                }
                if (inviteLinksCard != null) {
                    inviteLinksCard.setVisibility(admin ? View.VISIBLE : View.GONE);
                }
                if (signatureCard != null) signatureCard.setVisibility(admin ? View.VISIBLE : View.GONE);
                if (protectedCard != null) protectedCard.setVisibility(admin ? View.VISIBLE : View.GONE);
                renderAdmins(a, owner);
            });
        }, "channel-role").start();
    }

    private void renderAdmins(List<String> admins, boolean owner) {
        if (adminList == null) return;
        adminList.removeAllViews();
        String own = XmppManager.get(this).ownBareJid();
        for (String jid : admins) {
            final boolean self = own != null && own.equalsIgnoreCase(jid);
            TextView row = new TextView(this);
            String name = XmppManager.displayName(jid);
            row.setText(self ? getString(R.string.channel_admin_self, name) : name);
            row.setTextColor(getColor(R.color.text_primary));
            row.setTextSize(14);
            row.setPadding(0, 6, 0, 6);
            if (owner && !self) {
                final String target = jid;
                final String title = name;
                row.setOnClickListener(v -> confirmRevokeAdmin(target, title));
            }
            adminList.addView(row);
        }
    }

    private void confirmRevokeAdmin(String jid, String name) {
        com.haligali.messenger.ui.modal.AppDialogs.builder(this)
                .setTitle(R.string.channel_admin_revoke_title)
                .setMessage(getString(R.string.channel_admin_revoke_confirm, name))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.channel_admin_revoke, (d, w) -> changeAdmin(jid, false))
                .show();
    }

    private void showAddAdminDialog() {
        new Thread(() -> {
            List<String> members = new ArrayList<>();
            List<String> admins = new ArrayList<>();
            try { members = xmpp.channelMembers(roomJid); } catch (Throwable ignored) {}
            try { admins = xmpp.channelAdmins(roomJid); } catch (Throwable ignored) {}
            final List<String> candidates = new ArrayList<>();
            for (String jid : members) {
                boolean exists = false;
                for (String a : admins) if (a.equalsIgnoreCase(jid)) { exists = true; break; }
                if (!exists) candidates.add(jid);
            }
            runOnUiThread(() -> {
                if (candidates.isEmpty()) {
                    Toast.makeText(this, R.string.channel_admin_none, Toast.LENGTH_SHORT).show();
                    return;
                }
                String[] items = new String[candidates.size()];
                for (int i = 0; i < candidates.size(); i++) {
                    items[i] = XmppManager.displayName(candidates.get(i));
                }
                com.haligali.messenger.ui.modal.AppDialogs.builder(this)
                        .setTitle(R.string.channel_admin_pick)
                        .setItems(items, (d, which) -> changeAdmin(candidates.get(which), true))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            });
        }, "channel-admin-pick").start();
    }

    private void changeAdmin(String jid, boolean admin) {
        new Thread(() -> {
            boolean ok = false;
            try { ok = xmpp.setChannelAdmin(roomJid, jid, admin); } catch (Throwable ignored) {}
            final boolean done = ok;
            runOnUiThread(() -> {
                Toast.makeText(this, done
                                ? (admin ? R.string.channel_admin_added : R.string.channel_admin_removed)
                                : R.string.channel_admin_failed,
                        Toast.LENGTH_SHORT).show();
                applyRoleUi();
            });
        }, "channel-admin").start();
    }

    private void applyPrivacy(boolean isPrivate) {
        privateSwitch.setEnabled(false);
        new Thread(() -> {
            boolean ok = false;
            try { ok = xmpp.setChannelPrivate(roomJid, isPrivate); }
            catch (Throwable t) { DiagLog.w("CHANNEL", "privacy: " + t); }
            final boolean done = ok;
            runOnUiThread(() -> {
                privateSwitch.setEnabled(true);
                if (done) {
                    Toast.makeText(this,
                            isPrivate ? R.string.channel_private_on : R.string.channel_private_off,
                            Toast.LENGTH_SHORT).show();
                    loadMembers();
                } else {
                    bindingPrivate = true;
                    privateSwitch.setChecked(!isPrivate);
                    bindingPrivate = false;
                    Toast.makeText(this, R.string.channel_private_failed, Toast.LENGTH_SHORT).show();
                }
            });
        }, "channel-privacy").start();
    }

    /** @username is the MUC room localpart, so it only has to be displayed. */
    private void bindAddress() {
        String username = ChannelAddress.username(roomJid);
        if (channelUsername != null) {
            channelUsername.setText(username.isEmpty() ? roomJid
                    : getString(R.string.channel_address_username, username));
        }
        if (channelPublicLink != null) {
            channelPublicLink.setText(ChannelAddress.publicLink(roomJid));
        }
    }

    private void copyText(String text) {
        if (text == null || text.isEmpty()) return;
        try {
            android.content.ClipboardManager cm =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("HaliGali", text));
            Toast.makeText(this, R.string.channel_address_copied, Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            DiagLog.w("CHANNEL", "clipboard: " + t);
        }
    }

    /** Two short pickers: link lifetime, then usage limit. */
    private void showCreateLinkDialog() {
        final int[] days = {1, 7, 30, 0};
        final String[] expiry = {
                getString(R.string.channel_link_day_one),
                getString(R.string.channel_link_week),
                getString(R.string.channel_link_month),
                getString(R.string.channel_link_forever)
        };
        com.haligali.messenger.ui.modal.AppDialogs.builder(this)
                .setTitle(R.string.channel_link_expiry)
                .setItems(expiry, (d, which) -> showLinkUsesDialog(days[which]))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showLinkUsesDialog(final int days) {
        final int[] uses = {1, 10, 100, 0};
        final String[] labels = {
                "1", "10", "100", getString(R.string.channel_link_unlimited)
        };
        com.haligali.messenger.ui.modal.AppDialogs.builder(this)
                .setTitle(R.string.channel_link_uses)
                .setItems(labels, (d, which) -> {
                    ChannelInviteLinks.create(this, roomJid, days, uses[which]);
                    renderInviteLinks();
                    Toast.makeText(this, R.string.channel_link_created, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void renderInviteLinks() {
        if (inviteLinkList == null) return;
        inviteLinkList.removeAllViews();
        List<ChannelInviteLinks.Link> links = ChannelInviteLinks.list(this, roomJid);
        if (links.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.channel_link_empty);
            empty.setTextColor(getColor(R.color.text_secondary));
            empty.setTextSize(12);
            empty.setPadding(0, 4, 0, 4);
            inviteLinkList.addView(empty);
            return;
        }
        final java.text.DateFormat df =
                java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT);
        for (final ChannelInviteLinks.Link link : links) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, 6, 0, 6);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);

            TextView url = new TextView(this);
            url.setText(ChannelAddress.inviteLink(roomJid, link.token));
            url.setTextColor(getColor(R.color.text_primary));
            url.setTextSize(13);
            col.addView(url);

            String limit = link.maxUses > 0
                    ? String.valueOf(link.maxUses) : getString(R.string.channel_link_unlimited);
            StringBuilder meta = new StringBuilder(
                    getString(R.string.channel_link_meta, link.uses, limit));
            if (link.expiresAt > 0L) {
                meta.append(" · ").append(getString(R.string.channel_link_expires,
                        df.format(new java.util.Date(link.expiresAt))));
            }
            if (!link.usable()) {
                meta.append(" · ").append(getString(R.string.channel_link_meta_dead));
            }
            TextView metaView = new TextView(this);
            metaView.setText(meta.toString());
            metaView.setTextColor(getColor(R.color.text_secondary));
            metaView.setTextSize(11);
            col.addView(metaView);

            row.addView(col, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            if (link.usable()) {
                TextView revoke = new TextView(this);
                revoke.setText(R.string.channel_link_revoke);
                revoke.setTextColor(getColor(R.color.hg_primary_text));
                revoke.setTextSize(13);
                revoke.setPadding(12, 8, 0, 8);
                revoke.setOnClickListener(v -> {
                    ChannelInviteLinks.revoke(this, roomJid, link.token);
                    renderInviteLinks();
                    Toast.makeText(this, R.string.channel_link_revoked, Toast.LENGTH_SHORT).show();
                });
                row.addView(revoke);
            }

            row.setOnClickListener(v -> copyText(link.url(roomJid)));
            row.setContentDescription(getString(R.string.channel_link_copy_hint));
            inviteLinkList.addView(row);
        }
    }

    private void bindAutoDelete() {
        if (autoDeleteLabel == null) return;
        int sec = ChannelSettings.autoDeleteSeconds(this, roomJid);
        String label;
        if (sec <= 0) label = getString(R.string.channel_autodelete_never);
        else if (sec < 3600 * 2) label = getString(R.string.channel_autodelete_hour);
        else if (sec < 86400 * 2) label = getString(R.string.channel_autodelete_day);
        else label = getString(R.string.channel_autodelete_week);
        autoDeleteLabel.setText(label);
    }

    private void showAutoDeleteDialog() {
        final int[] vals = {0, 3600, 86400, 604800};
        final String[] labels = {
                getString(R.string.channel_autodelete_never),
                getString(R.string.channel_autodelete_hour),
                getString(R.string.channel_autodelete_day),
                getString(R.string.channel_autodelete_week)
        };
        com.haligali.messenger.ui.modal.AppDialogs.builder(this)
                .setTitle(R.string.channel_autodelete)
                .setItems(labels, (d, which) -> {
                    ChannelSettings.setAutoDeleteSeconds(this, roomJid, vals[which]);
                    bindAutoDelete();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void loadMembers() {
        new Thread(() -> {
            List<String> members = new ArrayList<>();
            try { members = xmpp.channelMembers(roomJid); } catch (Throwable ignored) {}
            final List<String> list = members;
            runOnUiThread(() -> {
                memberCount.setText(getResources().getQuantityString(
                        R.plurals.channel_members_count, list.size(), list.size()));
                memberList.removeAllViews();
                for (String jid : list) {
                    TextView row = new TextView(this);
                    row.setText(XmppManager.displayName(jid));
                    row.setTextColor(getColor(R.color.text_secondary));
                    row.setTextSize(13);
                    row.setPadding(0, 4, 0, 4);
                    memberList.addView(row);
                }
            });
        }, "channel-members").start();
    }
}
