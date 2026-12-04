package com.haligali.messenger.ui;

import android.widget.ImageView;

import com.stfalcon.chatkit.commons.ImageLoader;

/**
 * ChatKit {@link ImageLoader}. This demo has no remote avatars/images, so it's
 * a safe no-op; letter/initials avatars are rendered by ChatKit itself.
 * Production: load `url` with an image loader and cache (and load OMEMO-encrypted media securely).
 */
public class AppImageLoader implements ImageLoader {
    public static final AppImageLoader INSTANCE = new AppImageLoader();
    @Override public void loadImage(ImageView imageView, String url, Object payload) {
        // no-op; ChatKit draws default avatar. Nothing downloaded -> no CPU/network cost.
    }
}
