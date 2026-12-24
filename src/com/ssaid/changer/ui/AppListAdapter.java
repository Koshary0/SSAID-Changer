package com.ssaid.changer.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.ssaid.changer.R;
import com.ssaid.changer.core.AppCatalog;
import com.ssaid.changer.core.AppEntry;
import com.ssaid.changer.core.AppLibraryLogic;

import java.util.List;

final class AppListAdapter extends ArrayAdapter<AppEntry> {
    interface FavoriteListener {
        void onToggleFavorite(AppEntry app);
    }

    private static final int ACTION_COPY = 0x5a01;
    private static final int ACTION_FAVORITE = 0x5a02;
    private FavoriteListener favoriteListener;
    private String query = "";

    private java.util.Set<String> favorites =
            new java.util.LinkedHashSet<>();

    void setFavorites(java.util.Set<String> favorites) {
        this.favorites = favorites;
    }

    void setFavoriteListener(FavoriteListener listener) {
        this.favoriteListener = listener;
    }

    void setQuery(String query) {
        this.query = query == null ? ""
                : query.toLowerCase(java.util.Locale.ROOT);
    }

    private CharSequence highlighted(Context context, String text) {
        if (text == null || query.isEmpty()) {
            return text;
        }
        int index = text.toLowerCase(java.util.Locale.ROOT).indexOf(query);
        if (index < 0) {
            return text;
        }
        int matchEnd = index + query.length();
        int start = -1;
        int end = -1;
        int lowerPos = 0;
        for (int i = 0; i < text.length();) {
            int codePoint = text.codePointAt(i);
            int charCount = Character.charCount(codePoint);
            int lowerLength = new String(Character.toChars(codePoint))
                    .toLowerCase(java.util.Locale.ROOT).length();
            int nextLowerPos = lowerPos + lowerLength;
            if (start < 0 && index < nextLowerPos) {
                start = i;
            }
            if (end < 0 && matchEnd <= nextLowerPos) {
                end = i + charCount;
            }
            lowerPos = nextLowerPos;
            i += charCount;
        }
        if (start < 0) {
            start = Math.min(index, text.length());
        }
        if (end < 0) {
            end = Math.min(matchEnd, text.length());
        }
        start = Math.max(0, Math.min(start, text.length()));
        end = Math.max(start, Math.min(end, text.length()));
        if (end <= start) {
            return text;
        }
        android.text.SpannableString span =
                new android.text.SpannableString(text);
        span.setSpan(new android.text.style.ForegroundColorSpan(
                        context.getColor(R.color.primary)),
                start, end,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        span.setSpan(new android.text.style.StyleSpan(
                        android.graphics.Typeface.BOLD),
                start, end,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return span;
    }
    private static final class Holder {
        ImageView icon;
        TextView label;
        TextView packageName;
        LinearLayout chipRow;
        TextView ssaidChip;
        LinearLayout badges;
        TextView instantBadge;
        TextView sharedBadge;
        TextView favoriteBadge;
        TextView status;
        TextView note;
        AppEntry app;
        boolean favorite;
    }

    AppListAdapter(Context context, List<AppEntry> items) {
        super(context, 0, items);
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        Context context = getContext();
        Holder holder;
        LinearLayout row;
        boolean fresh = !(convertView instanceof LinearLayout
                && convertView.getTag() instanceof Holder);
        if (!fresh) {
            row = (LinearLayout) convertView;
            holder = (Holder) convertView.getTag();
        } else {
            row = buildRow(context);
            holder = (Holder) row.getTag();
        }

        Ui.touchable(row);
        Ui.touchable(holder.ssaidChip);
        AppEntry app = getItem(position);
        if (app == null) {
            return row;
        }
        holder.app = app;
        holder.favorite = AppLibraryLogic.isFavorite(favorites, app.userId, app.packageName);
        AppIconLoader.loadInto(holder.icon, app);
        Ui.hideFromAccessibility(holder.icon);
        holder.label.setText(highlighted(context, app.label));
        holder.packageName.setText(highlighted(context, app.packageName));
        holder.instantBadge.setVisibility(
                app.hasOverride ? View.VISIBLE : View.GONE);
        holder.sharedBadge.setVisibility(
                app.state == AppCatalog.STATE_SHARED_ENTRY
                        ? View.VISIBLE : View.GONE);
        holder.favoriteBadge.setVisibility(
                AppLibraryLogic.isFavorite(favorites, app.userId, app.packageName)
                        ? View.VISIBLE : View.GONE);
        holder.badges.setVisibility(app.hasOverride
                || app.state == AppCatalog.STATE_SHARED_ENTRY
                || AppLibraryLogic.isFavorite(favorites, app.userId, app.packageName)
                ? View.VISIBLE : View.GONE);
        if (app.state == AppCatalog.STATE_HAS_ENTRY
                || app.state == AppCatalog.STATE_SHARED_ENTRY) {
            holder.chipRow.setVisibility(View.VISIBLE);
            holder.ssaidChip.setText(app.ssaid);
            holder.ssaidChip.setContentDescription(context.getString(
                    R.string.row_copy_ssaid, app.ssaid));
            holder.ssaidChip.setOnClickListener(view -> {
                Ui.haptic(view, Ui.HAPTIC_TAP);
                ClipboardManager clipboard = (ClipboardManager)
                        context.getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(
                            ClipData.newPlainText("Android ID", app.ssaid));
                    Toast.makeText(context, R.string.copied,
                            Toast.LENGTH_SHORT).show();
                }
            });
            holder.ssaidChip.setClickable(true);
            holder.status.setVisibility(View.GONE);
        } else {
            holder.ssaidChip.setOnClickListener(null);
            holder.ssaidChip.setClickable(false);
            holder.chipRow.setVisibility(View.GONE);
            holder.status.setVisibility(View.VISIBLE);
            if (app.state == AppCatalog.STATE_NOT_LOADED) {
                holder.status.setText(R.string.row_ssaid_unknown);
                holder.status.setTextColor(context.getColor(R.color.error));
            } else if (app.state == AppCatalog.STATE_UNRESOLVED) {
                holder.status.setText(R.string.row_unresolved);
                holder.status.setTextColor(context.getColor(R.color.error));
            } else if (app.state
                    == AppCatalog.STATE_OTHER_USER_NO_FILE) {
                holder.status.setText(context.getString(
                        R.string.row_other_user_no_file, app.userId));
                holder.status.setTextColor(context.getColor(R.color.error));
            } else {
                holder.status.setText(R.string.row_no_entry);
                holder.status.setTextColor(
                        context.getColor(R.color.on_surface_variant));
            }
        }
        if (app.note != null && !app.note.isEmpty()) {
            holder.note.setText(app.note);
            holder.note.setVisibility(View.VISIBLE);
        } else {
            holder.note.setVisibility(View.GONE);
        }
        StringBuilder description = new StringBuilder();
        if (app.hasEntry()) {
            description.append(context.getString(
                    R.string.row_description_id, app.label,
                    app.packageName, app.ssaid));
        } else {
            description.append(context.getString(
                    R.string.row_description_status, app.label,
                    app.packageName,
                    holder.status.getText().toString()));
        }
        if (app.hasOverride) {
            description.append(". ").append(context.getString(
                    R.string.badge_instant));
        }
        if (app.state == AppCatalog.STATE_SHARED_ENTRY) {
            description.append(". ").append(context.getString(
                    R.string.badge_shared));
        }
        if (AppLibraryLogic.isFavorite(favorites, app.userId, app.packageName)) {
            description.append(". ").append(context.getString(
                    R.string.badge_favorite));
        }
        if (app.note != null && !app.note.isEmpty()) {
            description.append(". ").append(app.note);
        }
        row.setContentDescription(description.toString());
        row.animate().cancel();
        if (fresh && position < 12) {
            row.setAlpha(0f);
            row.setTranslationY(Ui.dpValue(context, 8));
            row.animate().alpha(1f).translationY(0f)
                    .setStartDelay(position * 24L)
                    .setDuration(200).start();
        } else {
            row.setAlpha(1f);
            row.setTranslationY(0f);
        }
        DynamicTheme.applyToViewTree(context, row);
        return row;
    }

    private LinearLayout buildRow(Context context) {
        int pad = Ui.dp(context, R.dimen.space_m);
        int gap = Ui.dp(context, R.dimen.space_s);

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_list_row);
        row.setPaddingRelative(pad, gap + Ui.dpValue(context, 2),
                pad, gap + Ui.dpValue(context, 2));
        row.setMinimumHeight(Ui.dp(context, R.dimen.list_row_min_height));
        row.setDescendantFocusability(
                ViewGroup.FOCUS_BLOCK_DESCENDANTS);

        Holder holder = new Holder();
        FrameLayout iconBox = new FrameLayout(context);
        int boxSize = Ui.dp(context, R.dimen.icon_container_size);
        iconBox.setLayoutParams(new LinearLayout.LayoutParams(boxSize, boxSize));
        iconBox.setBackgroundResource(R.drawable.bg_icon_container);
        holder.icon = new ImageView(context);
        int iconSize = Ui.dp(context, R.dimen.row_icon_size);
        FrameLayout.LayoutParams iconParams =
                new FrameLayout.LayoutParams(iconSize, iconSize);
        iconParams.gravity = Gravity.CENTER;
        holder.icon.setLayoutParams(iconParams);
        holder.icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iconBox.addView(holder.icon);
        row.addView(iconBox);

        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams columnParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        columnParams.setMarginStart(pad);
        column.setLayoutParams(columnParams);

        holder.label = Ui.text(context, R.style.Text_TitleMedium, "");
        holder.label.setSingleLine(false);
        holder.label.setMaxLines(2);
        holder.label.setEllipsize(TextUtils.TruncateAt.END);
        Ui.hideFromAccessibility(holder.label);
        holder.packageName = Ui.text(context, R.style.Text_MonoSmall, "");
        holder.packageName.setTextColor(
                context.getColor(R.color.on_surface_variant));
        holder.packageName.setSingleLine(false);
        holder.packageName.setMaxLines(2);
        holder.packageName.setTextDirection(View.TEXT_DIRECTION_LTR);
        holder.packageName.setEllipsize(TextUtils.TruncateAt.END);
        Ui.hideFromAccessibility(holder.packageName);
        column.addView(holder.label);
        column.addView(holder.packageName);

        holder.chipRow = new LinearLayout(context);
        holder.chipRow.setOrientation(LinearLayout.HORIZONTAL);
        holder.chipRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams chipRowParams =
                Ui.matchWrapTopMargin(context, R.dimen.space_xs);
        holder.chipRow.setLayoutParams(chipRowParams);
        holder.ssaidChip = Ui.text(context, R.style.Text_MonoSmall, "");
        holder.ssaidChip.setSingleLine(true);
        holder.ssaidChip.setTextDirection(View.TEXT_DIRECTION_LTR);
        holder.ssaidChip.setBackgroundResource(R.drawable.bg_ssaid_chip);
        holder.ssaidChip.setClickable(true);
        holder.ssaidChip.setFocusable(false);
        holder.ssaidChip.setFocusableInTouchMode(false);
        Ui.hideFromAccessibility(holder.ssaidChip);
        holder.ssaidChip.setGravity(Gravity.CENTER);
        holder.ssaidChip.setMinHeight(
                Ui.dp(context, R.dimen.touch_target));
        holder.ssaidChip.setMinWidth(
                Ui.dp(context, R.dimen.touch_target));
        int chipPadH = Ui.dpValue(context, 12);
        holder.ssaidChip.setPadding(chipPadH, 0, chipPadH, 0);
        holder.chipRow.addView(holder.ssaidChip);
        ImageView copyHint = Ui.icon(context, R.drawable.ic_copy, 14,
                R.color.on_surface_variant);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
                Ui.dpValue(context, 14), Ui.dpValue(context, 14));
        copyParams.setMarginStart(Ui.dp(context, R.dimen.space_xs));
        holder.chipRow.addView(copyHint, copyParams);
        holder.badges = new LinearLayout(context);
        holder.badges.setOrientation(LinearLayout.HORIZONTAL);
        holder.badges.setGravity(Gravity.CENTER_VERTICAL);
        holder.instantBadge = Ui.badge(context,
                context.getString(R.string.badge_instant), false);
        holder.sharedBadge = Ui.badge(context,
                context.getString(R.string.badge_shared), false);
        holder.favoriteBadge = Ui.badge(context,
                context.getString(R.string.badge_favorite), true);
        holder.badges.addView(holder.instantBadge);
        holder.badges.addView(holder.sharedBadge);
        holder.badges.addView(holder.favoriteBadge);
        Ui.hideFromAccessibility(holder.badges);
        column.addView(holder.chipRow);
        holder.badges.setLayoutParams(
                Ui.matchWrapTopMargin(context, R.dimen.space_xs));
        column.addView(holder.badges);

        holder.status = Ui.text(context, R.style.Text_BodySmall, "");
        holder.status.setSingleLine(false);
        holder.status.setLayoutParams(
                Ui.matchWrapTopMargin(context, R.dimen.space_xs));
        Ui.hideFromAccessibility(holder.status);
        column.addView(holder.status);

        holder.note = Ui.text(context, R.style.Text_BodySmall, "");
        holder.note.setSingleLine(false);
        holder.note.setTextColor(
                context.getColor(R.color.on_surface_variant));
        holder.note.setLayoutParams(
                Ui.matchWrapTopMargin(context, R.dimen.space_xs));
        Ui.hideFromAccessibility(holder.note);
        column.addView(holder.note);

        row.addView(column);
        row.setTag(holder);
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host,
                    android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                AppEntry current = holder.app;
                if (current == null) {
                    return;
                }
                if (current.hasEntry()) {
                    info.addAction(new android.view.accessibility
                            .AccessibilityNodeInfo.AccessibilityAction(
                            ACTION_COPY, context.getString(
                                    R.string.a11y_copy_id)));
                }
                info.addAction(new android.view.accessibility
                        .AccessibilityNodeInfo.AccessibilityAction(
                        ACTION_FAVORITE, context.getString(
                                holder.favorite
                                        ? R.string.a11y_remove_favorite
                                        : R.string.a11y_add_favorite)));
            }

            @Override
            public boolean performAccessibilityAction(View host,
                    int action, android.os.Bundle args) {
                AppEntry current = holder.app;
                if (current != null && action == ACTION_COPY
                        && current.hasEntry()) {
                    ClipboardManager clipboard = (ClipboardManager)
                            context.getSystemService(
                                    Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText(
                                "Android ID", current.ssaid));
                        Toast.makeText(context, R.string.copied,
                                Toast.LENGTH_SHORT).show();
                    }
                    return true;
                }
                if (current != null && action == ACTION_FAVORITE
                        && favoriteListener != null) {
                    favoriteListener.onToggleFavorite(current);
                    return true;
                }
                return super.performAccessibilityAction(host, action,
                        args);
            }
        });
        return row;
    }
}
