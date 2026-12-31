package com.osfans.mcpdict.wordlist;



import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.osfans.mcpdict.R;
import com.osfans.mcpdict.UI.TextDrawable;
import com.osfans.mcpdict.Util.FontUtil;
import com.osfans.mcpdict.Util.Pref;

import java.util.function.Consumer;

import me.zhanghai.android.fastscroll.PopupTextProvider;

/**
 * 詞表結果列表。
 * 只保留「詞頭 + 方言標籤 + 音標 + 註釋」，
 * 不加入 Unicode、異體字、收藏、字典連結等單字專屬功能。
 */
public class WordResultAdapter
        extends RecyclerView.Adapter<WordResultAdapter.ViewHolder>
        implements PopupTextProvider {

    private Cursor cursor;
    private boolean byLanguage;
    private java.util.Map<String,Integer> schemeColors = java.util.Collections.emptyMap();
    private final Consumer<String> showLanguageDetails;

    private final Consumer<String> showHeadwordMap;

    WordResultAdapter(Consumer<String> showLanguageDetails, Consumer<String> showHeadwordMap) {
        this.showLanguageDetails = showLanguageDetails;
        this.showHeadwordMap = showHeadwordMap;
    }

    @NonNull
    @Override
    public CharSequence getPopupText(@NonNull View view, int position) {
        if (cursor == null || position < 0 || position >= cursor.getCount()) return "";
        cursor.moveToPosition(position);
        return cursor.getString(byLanguage ? WordDB.COL_LANG : WordDB.COL_WORD);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        private final View heading;
        private final View headMap;
        private final TextView head;
        private final View languageView;
        private final TextDrawable.IBuilder labelBuilder;
        private final TextView text;

        ViewHolder(View view) {
            super(view);

            heading = view.findViewById(R.id.word_heading);
            headMap = view.findViewById(R.id.word_head_map);
            head = view.findViewById(R.id.head);
            head.setTextAppearance(R.style.FontDetail);
            FontUtil.setTypeface(head);
            head.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    view.getResources().getDimension(R.dimen.word_head_text_size));

            languageView = view.findViewById(R.id.textLang);
            int width = view.getResources().getDimensionPixelOffset(R.dimen.label_width);
            int height = view.getResources().getDimensionPixelOffset(R.dimen.label_height);
            labelBuilder = TextDrawable.builder().beginConfig().withBorder(3)
                    .width(width).height(height).endConfig().roundRect(5);
            view.setMinimumHeight(height);

            text = view.findViewById(R.id.text);
            text.setTextAppearance(R.style.FontDetail);
            text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    view.getResources().getDimension(R.dimen.word_text_size));
            FontUtil.setTypeface(text);

        }

        void bind(Cursor c, boolean byLanguage, Consumer<String> showLanguageDetails,
                  Consumer<String> showHeadwordMap, java.util.Map<String,Integer> schemeColors) {
            heading.setVisibility(View.GONE);
            headMap.setVisibility(View.GONE);
            headMap.setOnClickListener(null);
            languageView.setOnClickListener(null);
            text.setOnClickListener(null);
            languageView.setVisibility(View.GONE);
            text.setVisibility(View.GONE);

            if (c == null || c.getCount() == 0) {
                head.setTextSize(14);
                head.setText(R.string.word_no_matches);
                itemView.setPadding(0, 0, 0, 0);
                heading.setVisibility(View.VISIBLE);
                return;
            }

            head.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    head.getResources().getDimension(R.dimen.word_head_text_size));

            int position = c.getPosition();
            String lastWord = "";
            String lastLang = "";

            if (position > 0) {
                c.moveToPrevious();
                lastWord = c.getString(WordDB.COL_WORD);
                lastLang = c.getString(WordDB.COL_LANG);
                c.moveToNext();
            }

            String word = c.getString(WordDB.COL_WORD);
            String lang = c.getString(WordDB.COL_LANG);
            String ipa = c.getString(WordDB.COL_IPA);
            String definition = c.getString(WordDB.COL_DEFINITION);
            String note = c.getString(WordDB.COL_NOTE);
            String spelling = c.getString(WordDB.COL_SPELLING);

            if (!byLanguage && !word.equals(lastWord)) {
                SpannableStringBuilder title = new SpannableStringBuilder();
                title.append(
                        word,
                        new ForegroundColorSpan(androidx.core.content.ContextCompat.getColor(head.getContext(), R.color.word_head_color)),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                );
                head.setText(title);
                heading.setVisibility(View.VISIBLE);
                headMap.setVisibility(View.VISIBLE);
                headMap.setContentDescription(headMap.getResources().getString(R.string.word_head_map_label, word));
                headMap.setOnClickListener(v -> showHeadwordMap.accept(word));
                lastLang = "";
            }

            // Give a new language group breathing room, including short one-line results.
            boolean startsLanguage = !TextUtils.isEmpty(lang) && !lang.equals(lastLang);
            int topGap = startsLanguage && position > 0
                    ? Math.round(3 * itemView.getResources().getDisplayMetrics().density) : 0;
            itemView.setPadding(0, topGap, 0, 0);
            itemView.setMinimumHeight(itemView.getResources().getDimensionPixelSize(R.dimen.label_height) + topGap);

            if (!TextUtils.isEmpty(lang)) {
                if (startsLanguage) {
                    Integer color = schemeColors.get(lang);
                    int mainColor = color == null ? WordDB.getColor(lang) : color;
                    int subColor = color == null ? WordDB.getSubColor(lang) : color;
                    labelBuilder.borderColor(Integer.MIN_VALUE);
                    labelBuilder.borderThickness(3);
                    Drawable drawable = labelBuilder.build(lang, mainColor, subColor);
                    drawable.setBounds(0, 0, drawable.getMinimumWidth(), drawable.getMinimumHeight());
                    languageView.setBackground(drawable);
                    languageView.setContentDescription(
                            WordDB.getLanguageNameByLabel(lang)
                    );
                    languageView.setOnClickListener(v ->
                            WordReadingMenu.showLanguage(v, c, position, byLanguage, showLanguageDetails));
                    languageView.setVisibility(View.VISIBLE);
                } else {
                    languageView.setVisibility(View.INVISIBLE);
                }
                // The first reading beside a label has the same actions as subsequent readings.
                text.setOnClickListener(v -> {
                    if (!text.hasSelection()) WordReadingMenu.showWord(v, c, position);
                });

                SpannableStringBuilder result = new SpannableStringBuilder(
                        WordPresentation.format(word, ipa, definition, note, spelling, byLanguage,
                                Pref.getBool(R.string.word_show_spelling,false)));
                if (byLanguage && !word.trim().isEmpty()) {
                    result.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                            0, word.trim().length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    result.setSpan(new ForegroundColorSpan(androidx.core.content.ContextCompat.getColor(
                                    text.getContext(), R.color.word_inline_head_color)),
                            0, word.trim().length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                text.setText(result);
                text.setVisibility(View.VISIBLE);
            }
        }
    }

    public void changeCursor(Cursor next) {
        changeCursor(next, byLanguage);
    }

    public void changeCursor(Cursor next, boolean languageMode) {
        byLanguage = languageMode;
        if (cursor == next) return;
        if (cursor != null) cursor.close();
        cursor = next;
        schemeColors = next == null ? java.util.Collections.emptyMap() : WordPrefs.resultColors();
        if (cursor != null) cursor.moveToFirst();
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.word_result_item, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        if (cursor != null) cursor.moveToPosition(position);
        holder.bind(cursor, byLanguage, showLanguageDetails, showHeadwordMap, schemeColors);
    }

    @Override
    public int getItemCount() {
        if (cursor == null) return 0;
        return cursor.getCount() == 0 ? 1 : cursor.getCount();
    }
}
