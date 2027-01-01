package in.samvault.personal;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import java.net.URI;
import java.util.Locale;

final class AccountIcons {
    private static final int[] TILE_COLORS = {
            0xffc4b5fd, 0xff9fe8e7, 0xfffac1d7, 0xffffd39d, 0xffb9dcff, 0xffc9ebae
    };
    private static final Brand[] BRANDS = {
        new Brand(R.drawable.brand_google, "google.com google.co.in", "google; google account"),
        new Brand(R.drawable.brand_gmail, "gmail.com mail.google.com", "gmail; google mail"),
        new Brand(R.drawable.brand_youtube, "youtube.com youtu.be", "youtube; youtube studio"),
        new Brand(R.drawable.brand_instagram, "instagram.com", "instagram; instagram business"),
        new Brand(R.drawable.brand_facebook, "facebook.com fb.com", "facebook; facebook business"),
        new Brand(R.drawable.brand_whatsapp, "whatsapp.com wa.me", "whatsapp; whatsapp business"),
        new Brand(R.drawable.brand_github, "github.com", "github"),
        new Brand(R.drawable.brand_spotify, "spotify.com", "spotify"),
        new Brand(R.drawable.brand_paypal, "paypal.com", "paypal"),
        new Brand(R.drawable.brand_netflix, "netflix.com", "netflix"),
        new Brand(R.drawable.brand_telegram, "telegram.org t.me", "telegram"),
        new Brand(R.drawable.brand_discord, "discord.com discord.gg", "discord"),
        new Brand(R.drawable.brand_x, "x.com twitter.com", "x; twitter"),
        new Brand(R.drawable.brand_reddit, "reddit.com", "reddit"),
        new Brand(R.drawable.brand_apple, "apple.com icloud.com", "apple; apple id; icloud"),
        new Brand(R.drawable.brand_shopify, "shopify.com myshopify.com", "shopify"),
        new Brand(R.drawable.brand_razorpay, "razorpay.com", "razorpay"),
        new Brand(R.drawable.brand_stripe, "stripe.com", "stripe")
    };

    static View create(Context context, VaultStore.Entry entry) {
        Bitmap custom = decodeCustom(entry.logo);
        if (custom != null) {
            ImageView photo = new ImageView(context);
            photo.setImageBitmap(custom);
            photo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            photo.setClipToOutline(true);
            style(context, photo, 0xfff5f4ff);
            return photo;
        }
        int logo = lookup(entry.name, entry.site);
        if (logo != 0) {
            ImageView icon = new ImageView(context);
            icon.setImageResource(logo);
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            int padding = Math.round(context.getResources().getDisplayMetrics().density * 10);
            icon.setPadding(padding, padding, padding, padding);
            style(context, icon, 0xfff5f4ff);
            return icon;
        }
        TextView tile = new TextView(context);
        tile.setText(initials(entry.name));
        tile.setTextColor(Color.rgb(30, 25, 52));
        tile.setTextSize(17);
        tile.setGravity(Gravity.CENTER);
        tile.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        int index = Math.floorMod(entry.name.toLowerCase(Locale.ROOT).hashCode(), TILE_COLORS.length);
        style(context, tile, TILE_COLORS[index]);
        return tile;
    }

    static String prepareCustom(byte[] source) throws IOException {
        BitmapFactory.Options bounds = bounds(source);
        if (!validDimensions(bounds, 16_384)) {
            throw new IOException("Unsupported image");
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / options.inSampleSize > 160) {
            options.inSampleSize *= 2;
        }
        Bitmap original = BitmapFactory.decodeByteArray(source, 0, source.length, options);
        if (original == null) throw new IOException("Cannot decode image");
        Bitmap small = original;
        try {
            float factor = Math.min(1f, 96f / Math.max(original.getWidth(), original.getHeight()));
            if (factor < 1f) {
                small = Bitmap.createScaledBitmap(original, Math.max(1, Math.round(original.getWidth() * factor)),
                        Math.max(1, Math.round(original.getHeight() * factor)), true);
            }
            ByteArrayOutputStream encoded = new ByteArrayOutputStream();
            if (!small.compress(Bitmap.CompressFormat.WEBP_LOSSY, 78, encoded)) {
                throw new IOException("Cannot encode logo");
            }
            String logo = Base64.encodeToString(encoded.toByteArray(), Base64.NO_WRAP);
            if (logo.length() > VaultStore.MAX_LOGO_TEXT) throw new IOException("Image is too large");
            return logo;
        } finally {
            if (small != original) small.recycle();
            original.recycle();
        }
    }

    private static Bitmap decodeCustom(String encoded) {
        if (encoded.isEmpty() || encoded.length() > VaultStore.MAX_LOGO_TEXT) return null;
        try {
            byte[] bytes = Base64.decode(encoded, Base64.NO_WRAP);
            if (!validDimensions(bounds(bytes), 96)) return null;
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static BitmapFactory.Options bounds(byte[] source) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(source, 0, source.length, bounds);
        return bounds;
    }

    private static boolean validDimensions(BitmapFactory.Options bounds, int limit) {
        return bounds.outHeight > 0 && bounds.outWidth > 0 && bounds.outWidth <= limit && bounds.outHeight <= limit;
    }

    static int lookup(String name, String website) {
        if (!website.isEmpty()) {
            String host = host(website);
            if (host == null) return 0;
            int best = 0;
            int longest = 0;
            for (Brand brand : BRANDS) {
                for (String domain : brand.domains) {
                    if ((host.equals(domain) || host.endsWith("." + domain)) && domain.length() > longest) {
                        best = brand.icon;
                        longest = domain.length();
                    }
                }
            }
            return best;
        }
        String normalized = name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        for (Brand brand : BRANDS) {
            for (String alias : brand.aliases) {
                if (alias.equals(normalized)) return brand.icon;
            }
        }
        return 0;
    }

    private static String host(String website) {
        String candidate = website.trim();
        try {
            URI uri = URI.create(candidate.contains("://") ? candidate : "https://" + candidate);
            String host = uri.getHost();
            if (host == null || !(uri.getScheme().equalsIgnoreCase("https") || uri.getScheme().equalsIgnoreCase("http"))) {
                return null;
            }
            return host.toLowerCase(Locale.ROOT).replaceFirst("\\.$", "");
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static String initials(String name) {
        StringBuilder result = new StringBuilder();
        for (String part : name.trim().split("\\s+")) {
            if (part.isEmpty()) continue;
            result.appendCodePoint(Character.toUpperCase(part.codePointAt(0)));
            if (result.codePointCount(0, result.length()) == 2) break;
        }
        return result.length() == 0 ? "?" : result.toString();
    }

    private static void style(Context context, View view, int color) {
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(color);
        surface.setCornerRadius(13 * context.getResources().getDisplayMetrics().density);
        view.setBackground(surface);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private static final class Brand {
        final int icon;
        final String[] domains;
        final String[] aliases;

        Brand(int icon, String domains, String aliases) {
            this.icon = icon;
            this.domains = domains.split(" ");
            this.aliases = aliases.split("; ");
        }
    }

    private AccountIcons() {}
}
