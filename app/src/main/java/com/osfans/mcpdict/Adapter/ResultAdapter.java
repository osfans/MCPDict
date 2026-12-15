package com.osfans.mcpdict.Adapter;

import static com.osfans.mcpdict.DB.BA;
import static com.osfans.mcpdict.DB.COL_FIRST_DICT;
import static com.osfans.mcpdict.DB.COL_HZ;
import static com.osfans.mcpdict.DB.COL_IPA;
import com.osfans.mcpdict.custom.CustomResults;
import com.osfans.mcpdict.UI.ListReadings;
import com.osfans.mcpdict.custom.CustomSchemes;
import static com.osfans.mcpdict.DB.COL_LANG;
import static com.osfans.mcpdict.DB.COL_LAST_DICT;
import static com.osfans.mcpdict.DB.COL_ZS;
import static com.osfans.mcpdict.DB.HZ;
import static com.osfans.mcpdict.DB.VARIANTS;
import static com.osfans.mcpdict.DB.getColor;
import static com.osfans.mcpdict.DB.getLabel;
import static com.osfans.mcpdict.DB.getResult;
import static com.osfans.mcpdict.DB.getSubColor;
import static com.osfans.mcpdict.DB.getUnicode;

import android.content.Intent;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.text.Layout;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.ImageSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.TypefaceSpan;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.appcompat.widget.PopupMenu;
import androidx.core.text.HtmlCompat;
import androidx.core.view.MenuCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.osfans.mcpdict.DB;
import com.osfans.mcpdict.DictFragment;
import com.osfans.mcpdict.Orth.DisplayHelper;
import com.osfans.mcpdict.Favorite.FavoriteDialogs;
import com.osfans.mcpdict.MainActivity;
import com.osfans.mcpdict.Orth.BaiSha;
import com.osfans.mcpdict.Orth.HanZi;
import com.osfans.mcpdict.Util.Pref;
import com.osfans.mcpdict.R;
import com.osfans.mcpdict.UI.MapView;
import com.osfans.mcpdict.UI.PopupSpan;
import com.osfans.mcpdict.UI.TextDrawable;
import com.osfans.mcpdict.Util.FontUtil;
import com.osfans.mcpdict.Util.App;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import me.zhanghai.android.fastscroll.PopupTextProvider;

public class ResultAdapter extends RecyclerView.Adapter<ResultAdapter.ViewHolder> implements PopupTextProvider {

    private Cursor mCursor = null;
    boolean isMainPage;
    private static final Pattern READING_SEPARATOR = Pattern.compile("[\\t\\r\\n]| / |、");

    @NonNull
    @Override
    public CharSequence getPopupText(@NonNull View view, int position) {
        if (mCursor == null || position == 0) return "";
        return ListReadings.isMerged(mCursor) ? "" : mCursor.getString(COL_HZ);
    }

    /**
     * Provide a reference to the type of views that you are using
     * (custom ViewHolder)
     */
    public static class ViewHolder extends RecyclerView.ViewHolder implements View.OnClickListener {
        private final TextView mTextView, mTvHead;
        TextDrawable.IBuilder builder;
        String lastLang, lastHz;
        View mView, mViewLang;
        private SpeechLink pressedSpeech;

        public ViewHolder(View view) {
            super(view);
            mView = view;
            // Define click listener for the ViewHolder's View
            mTvHead = view.findViewById(R.id.head);
            mTvHead.setTextAppearance(R.style.FontDetail);
            FontUtil.setTypeface(mTvHead);
            mTvHead.setMovementMethod(LinkMovementMethod.getInstance());
            mTvHead.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
            mViewLang = view.findViewById(R.id.textLang);
            mViewLang.setOnClickListener(this);
            mTextView = view.findViewById(R.id.text);
            mTextView.setTextAppearance(R.style.FontDetail);
            FontUtil.setTypeface(mTextView);
            mTextView.setOnTouchListener((v, event) -> {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) pressedSpeech = speechLinkAt(mTextView, event);
                if (pressedSpeech != null) {
                    if (action == MotionEvent.ACTION_UP) {
                        SpeechLink speech = pressedSpeech;
                        pressedSpeech = null;
                        if (speech == speechLinkAt(mTextView, event)) speech.onClick(v);
                    } else if (action == MotionEvent.ACTION_CANCEL) {
                        pressedSpeech = null;
                    }
                    return true;
                }
                if (action == MotionEvent.ACTION_UP && !mTextView.hasSelection()) {
                    onClick(v);
                    v.performClick();
                }
                return false;
            });
            int width = view.getResources().getDimensionPixelOffset(R.dimen.label_width);
            int height = view.getResources().getDimensionPixelOffset(R.dimen.label_height);
            builder = TextDrawable.builder()
                    .beginConfig()
                    .withBorder(3)
                    .width(width)  // width in px
                    .height(height) // height in px
                    .endConfig()
                    .roundRect(5);
        }

        public void checkLast(Cursor cursor) {
            int position = cursor.getPosition();
            if (position == 0) {
                lastHz = "";
                lastLang = "";
                return;
            }
            cursor.moveToPrevious();
            lastHz = cursor.getString(COL_HZ);
            lastLang = CustomResults.key(cursor);
            cursor.moveToNext();
        }

        public void showFavorite(String hz, String comment) {
            if (comment != null) {
                FavoriteDialogs.view(hz, comment);
            } else {
                FavoriteDialogs.add(hz);
            }
        }

        public void showMap(String hz) {
            new MapView(mView.getContext(), hz).show();
        }

        public void set(Cursor cursor, boolean isMainPage) {
            pressedSpeech = null;
            mTvHead.setVisibility(View.GONE);
            mViewLang.setVisibility(View.GONE);
            mTextView.setVisibility(View.GONE);
            if (isMainPage && TextUtils.isEmpty(Pref.getInput())) {
                mTvHead.setText(HtmlCompat.fromHtml(DB.getIntro(), HtmlCompat.FROM_HTML_MODE_COMPACT));
                mTvHead.setVisibility(View.VISIBLE);
                return;
            }
            if (cursor == null || cursor.getCount() == 0) {
                mTvHead.setText(R.string.no_matches);
                mTvHead.setVisibility(View.VISIBLE);
                return;
            }
            checkLast(cursor);
            String hz = cursor.getString(COL_HZ);
            String comment = getResult(String.format("select comment from user.favorite where hz = '%s'", hz));
            boolean bFavorite = (comment != null);
            boolean merged=ListReadings.isMerged(cursor);
            boolean bNewHz = !merged && !hz.contentEquals(lastHz);
            SpannableStringBuilder ssb = new SpannableStringBuilder();
            if (bNewHz && !merged) {
                lastLang = "";
                if (isMainPage) {
                    ssb.append(hz, new ForegroundColorSpan(getColor(HZ)), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    ssb.setSpan(new RelativeSizeSpan(1.8f), 0, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                // Variants
                String s = cursor.getString(cursor.getColumnIndexOrThrow(VARIANTS));
                if (!TextUtils.isEmpty(s) && !s.contentEquals(hz)) {
                    s = String.format("(%s)", s);
                    ssb.append(s, new ForegroundColorSpan(mView.getResources().getColor(R.color.dim, mView.getContext().getTheme())), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                int color = mView.getResources().getColor(R.color.accent, mView.getContext().getTheme());
                // Unicode
                String unicode = HanZi.toUnicode(hz);
                Cursor dictCursor = DB.getDictCursor(hz);
                if (dictCursor.getCount() == 1) {
                    dictCursor.moveToFirst();
                    ssb.append(" " + unicode + " ", new PopupSpan(DisplayHelper.formatPopUp(hz, COL_HZ, getUnicode(dictCursor)), COL_HZ, color), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    for (int i = COL_FIRST_DICT; i <= COL_LAST_DICT; i++) {
                        s = dictCursor.getString(i);
                        if (!TextUtils.isEmpty(s)) {
                            ssb.append(" " + getLabel(i) + " ", new PopupSpan(DisplayHelper.formatPopUp(hz, i, s), i, color), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        }
                    }
                }
                dictCursor.close();
                // Map
                ssb.append(DB.MAP + " ", new PopupSpan(hz, 0, color) {
                    @Override
                    public void onClick(@NonNull View view) {
                        view.post(() -> showMap(hz));
                    }
                }, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                // Favorite
                if (isMainPage) {
                    String label = bFavorite ? "⭐":"⛤";
                    ssb.append(" " + label + " ", new PopupSpan(hz, 0, color) {
                        @Override
                        public void onClick(@NonNull View view) {
                            showFavorite(hz, comment);
                        }
                    }, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                mTvHead.setText(ssb);
                mTvHead.setVisibility(View.VISIBLE);
            }
            String lang = cursor.getString(COL_LANG);
            String ipa = cursor.getString(COL_IPA);
            ssb.clear();
            if (!TextUtils.isEmpty(lang)) {
                if (CustomResults.key(cursor).contentEquals(lastLang)) {
                    mViewLang.setVisibility(View.INVISIBLE);
                } else {
                    int endangeredBorderColor = DB.getHistoryColor(lang);
                    boolean hasEndangeredColor = endangeredBorderColor != android.graphics.Color.TRANSPARENT;
                    builder.borderColor(endangeredBorderColor == android.graphics.Color.TRANSPARENT ? Integer.MIN_VALUE : endangeredBorderColor);
                    builder.borderThickness(hasEndangeredColor ? 6 : 3);
                    boolean colorByScheme = Pref.getBool(R.string.pref_key_custom_language_color_by_scheme, false)
                            && Pref.getFilter() == DB.FILTER.CUSTOM;
                    Drawable drawable;
                    if (colorByScheme) {
                        int c = CustomSchemes.color(CustomResults.color(cursor), lang);
                        drawable = builder.build(lang, c, c);
                        ((TextDrawable) drawable).setTextColor(android.graphics.Color.WHITE);
                    } else {
                        drawable = builder.build(lang, getColor(lang), getSubColor(lang));
                    }
                    drawable.setBounds(0, 0, drawable.getMinimumWidth(), drawable.getMinimumHeight());
                    mViewLang.setBackground(drawable);
                    mViewLang.setVisibility(View.VISIBLE);
                }
                boolean hasReading = !TextUtils.isEmpty(ipa);
                mViewLang.setContentDescription(DB.getLanguageByLabel(lang) + " " + CustomResults.group(cursor));
                mTextView.setEnabled(hasReading);
                if (!hasReading) {
                    mTextView.setText(R.string.missing_reading);
                    mTextView.setVisibility(View.VISIBLE);
                    return;
                }
                if(merged) {
                    ssb.append("[");int start=ssb.length();ssb.append(hz);
                    ssb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),start,ssb.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    ssb.append("] ");
                }
                if (mView.getContext() instanceof MainActivity activity && activity.showIpaSpeechButtons()) {
                    appendPlayableReadings(ssb, activity, lang, ipa);
                } else {
                    ssb.append(formatReading(lang, ipa));
                }
                String zs = cursor.getString(COL_ZS);
                if (!TextUtils.isEmpty(zs)) {
                    zs = DisplayHelper.formatZS(hz, zs);
                    ssb.append(HtmlCompat.fromHtml(zs, HtmlCompat.FROM_HTML_MODE_COMPACT));
                }
                mTextView.setText(ssb);
                mTextView.setVisibility(View.VISIBLE);
            }
        }

        private static CharSequence formatReading(String language, String raw) {
            String html = DisplayHelper.formatIPA(language, raw).toString();
            if (html.contains("<") && !html.contains(">")) html = html.replace("<", "&lt;");
            return HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT);
        }

        private void appendPlayableReadings(SpannableStringBuilder text, MainActivity activity, String language, String raw) {
            Matcher separators = READING_SEPARATOR.matcher(raw);
            int start = 0;
            while (separators.find()) {
                appendPlayableReading(text, activity, language, raw.substring(start, separators.start()));
                text.append(separators.group().equals("\t") ? " " : separators.group());
                start = separators.end();
            }
            appendPlayableReading(text, activity, language, raw.substring(start));
        }

        private void appendPlayableReading(SpannableStringBuilder text, MainActivity activity, String language, String raw) {
            if (raw.isBlank()) return;
            if (language.equals(DB.GY) || language.equals(DB.ZT) || language.equals(DB.ZYYY)) {
                appendHistoricalReadings(text, activity, language, raw);
                return;
            }
            text.append(formatReading(language, raw));
            if (raw.codePoints().anyMatch(c -> Character.isLetter(c) && Character.UnicodeScript.of(c) != Character.UnicodeScript.HAN)) {
                appendSpeechLink(text, activity, language, raw, "");
                text.append(' ');
            }
        }

        private void appendHistoricalReadings(SpannableStringBuilder text, MainActivity activity, String language, String raw) {
            String marker = "\ufdd0";
            List<String> readings = new ArrayList<>();
            CharSequence html = DisplayHelper.formatHistoricalIPA(language, raw, reading -> {
                readings.add(reading);
                return marker;
            });
            Spanned formatted = HtmlCompat.fromHtml(html.toString(), HtmlCompat.FROM_HTML_MODE_COMPACT);
            String plain = formatted.toString();
            int start = 0;
            for (String reading : readings) {
                int end = plain.indexOf(marker, start);
                if (end < 0) break;
                text.append(formatted, start, end);
                if (!reading.isBlank()) appendSpeechLink(text, activity, language, raw, reading);
                start = end + marker.length();
            }
            text.append(formatted, start, formatted.length());
            if (start == formatted.length() && start != 0) text.append(' ');
        }

        private void appendSpeechLink(SpannableStringBuilder text, MainActivity activity,
                                      String language, String raw, String preferred) {
            Drawable speaker = AppCompatResources.getDrawable(activity, R.drawable.ic_ipa_speaker);
            if (speaker == null) return;
            int size = Math.round(mTextView.getTextSize() * 1.05f);
            speaker.setBounds(0, 0, size, size);
            ImageSpan icon = new ImageSpan(speaker, ImageSpan.ALIGN_BASELINE);
            if (Build.VERSION.SDK_INT >= 30) icon.setContentDescription(activity.getString(R.string.ipa_voice_play));
            text.append('\u00a0');
            int start = text.length();
            text.append('\ufffc');
            text.setSpan(icon, start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new SpeechLink(activity, language, raw, preferred, size), start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        private static SpeechLink speechLinkAt(TextView view, MotionEvent touch) {
            if (!(view.getText() instanceof Spanned text)) return null;
            Layout layout = view.getLayout();
            if (layout == null) return null;
            float x = touch.getX() - view.getTotalPaddingLeft() + view.getScrollX();
            float y = touch.getY() - view.getTotalPaddingTop() + view.getScrollY();
            if (y < 0 || y >= layout.getHeight()) return null;
            int line = layout.getLineForVertical((int) y);
            for (SpeechLink link : text.getSpans(layout.getLineStart(line), layout.getLineEnd(line), SpeechLink.class)) {
                int start = text.getSpanStart(link);
                if (layout.getLineForOffset(start) != line) continue;
                float left = layout.getPrimaryHorizontal(start);
                if (x >= left && x < left + link.width) return link;
            }
            return null;
        }

        private static final class SpeechLink extends ClickableSpan {
            private final MainActivity activity;
            private final String language, reading, preferred;
            private final int width;

            SpeechLink(MainActivity activity, String language, String reading, String preferred, int width) {
                this.activity = activity;
                this.language = language;
                this.reading = reading;
                this.preferred = preferred;
                this.width = width;
            }

            @Override public void onClick(@NonNull View view) {
                activity.playIpa(language, reading, preferred);
            }
        }

        public Cursor getCursor() {
            ResultAdapter adapter = (ResultAdapter) getBindingAdapter();
            if (adapter != null) {
                Cursor cursor = adapter.getCursor();
                if (cursor != null) {
                    int position = getBindingAdapterPosition();
                    if (position >= 0 && position < cursor.getCount()) cursor.moveToPosition(position);
                }
                return cursor;
            }
            return null;
        }

        private Intent getLinkIntent(String link, String hz) {
            if (TextUtils.isEmpty(link)) return null;
            String big5 = null;
            String hex = HanZi.toUnicodeHex(hz);
            try {
                big5 = URLEncoder.encode(hz, "big5");
            } catch (Exception ignored) {
            }
            if (Objects.requireNonNull(big5).equals("%3F")) big5 = null;    // Unsupported character
            link = String.format(link, hz, hex, big5);
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            return intent;
        }

        private Intent getDictIntent(String lang, String hz) {
            String link = DB.getDictLink(lang);
            return getLinkIntent(link, hz);
        }

        @Override
        public void onClick(View v) {
            Cursor cursor = getCursor();
            if (cursor == null) return;
            if (TextUtils.isEmpty(cursor.getString(COL_IPA))) {
                if (v == mViewLang) App.info(v.getContext(), cursor.getString(COL_LANG));
                return;
            }
            PopupMenu popupMenu = new PopupMenu(v.getContext(), v);
            Menu menu = popupMenu.getMenu();
            popupMenu.getMenuInflater().inflate(R.menu.item, menu);
            MenuCompat.setGroupDividerEnabled(menu, true);
            MenuItem item;
            String hz = cursor.getString(COL_HZ);
            String lang = cursor.getString(COL_LANG);
            String language = DB.getLanguageByLabel(lang);
            item = menu.findItem(R.id.menu_item_goto_info);
            item.setTitle(String.format(Objects.requireNonNull(item.getTitle()).toString(), language));
            item.setOnMenuItemClickListener(i -> {
                App.info(v.getContext(), lang);
                return true;
            });
            item = menu.findItem(R.id.menu_item_custom_language);
            boolean isCustom = App.isCustomLanguage(language);
            item.setTitle(Pref.getString(isCustom ? R.string.rm_from_custom_language : R.string.add_to_custom_language));
            item.setOnMenuItemClickListener(i -> {
                DictFragment dictFragment = ((MainActivity) v.getContext()).getDictionaryFragment();
                dictFragment.updateCustomLanguage(language);
                Toast.makeText(v.getContext(), Pref.getString(App.isCustomLanguage(language) ? R.string.add_to_custom_language_done : R.string.rm_from_custom_language_done, language), Toast.LENGTH_SHORT).show();
                return true;
            });
            item = menu.findItem(R.id.menu_item_copy_lang_current_reading);
            item.setTitle(Pref.getString(R.string.copy_lang_current_reading, hz));
            String ipa = cursor.getString(COL_IPA);
            item.setOnMenuItemClickListener(i -> {
                String zs = cursor.getString(COL_ZS);
                if (!TextUtils.isEmpty(zs)) zs = String.format("{%s}", DisplayHelper.formatJS(hz, zs));
                String reading = String.format("[%s] %s %s%s", lang, hz, DisplayHelper.getIPA(lang, ipa), zs);
                return App.copyText(reading);
            });
            item = menu.findItem(R.id.menu_item_copy_lang_all_readings);
            item.setTitle(Pref.getString(R.string.copy_lang_all_readings, hz));
            item.setOnMenuItemClickListener(i -> {
                int pos = cursor.getPosition();
                StringBuilder reading = new StringBuilder();
                reading.append(String.format("%s [%s]\n", hz, lang));
                for (cursor.moveToFirst(); !cursor.isAfterLast(); cursor.moveToNext()) {
                    String hz1 = cursor.getString(COL_HZ);
                    String lang1 = cursor.getString(COL_LANG);
                    if (!hz1.contentEquals(hz) || !lang1.contentEquals(lang)) continue;
                    String ipa1 = cursor.getString(COL_IPA);
                    String zs1 = cursor.getString(COL_ZS);
                    if (!TextUtils.isEmpty(zs1)) zs1 = String.format("{%s}", DisplayHelper.formatJS(hz, zs1));
                    reading.append(String.format("%s%s\n", DisplayHelper.getIPA(lang1, ipa1), zs1));
                }
                cursor.moveToPosition(pos);
                return App.copyText(reading.toString().trim());
            });
            item = menu.findItem(R.id.menu_item_copy_readings);
            item.setTitle(Pref.getString(R.string.copy_readings, hz));
            item.setOnMenuItemClickListener(i -> {
                StringBuilder books = new StringBuilder("<br><h2>參考資料</h2>");
                String lang0 = "";
                int pos = cursor.getPosition();
                StringBuilder reading = new StringBuilder();
                reading.append(String.format("<h2>%s的讀音</h2><table><thead><tr><th>方言點</th><th>讀音</th><th>註釋</th></tr></thead><tbody>", hz));
                StringBuilder readingText = new StringBuilder();
                readingText.append(String.format("%s的讀音\n", hz));
                for (cursor.moveToFirst(); !cursor.isAfterLast(); cursor.moveToNext()) {
                    String hz1 = cursor.getString(COL_HZ);
                    if (!hz1.contentEquals(hz)) continue;
                    String lang1 = cursor.getString(COL_LANG);
                    String ipa1 = cursor.getString(COL_IPA);
                    String zs1 = cursor.getString(COL_ZS);
                    if (!TextUtils.isEmpty(zs1)) zs1 = DisplayHelper.formatJS(hz, zs1);
                    reading.append(String.format("<tr><td>%s</td><td>%s</td><td>%s</td></tr>", lang1.contentEquals(lang0) ? "" : lang1, DisplayHelper.getIPA(lang1, ipa1), zs1));
                    readingText.append(String.format("%s %s%s\n", lang1.contentEquals(lang0) ? "" : "[" + lang1 + "]", DisplayHelper.getIPA(lang1, ipa1), zs1));
                    if (!lang1.contentEquals(lang0)) {
                        String book = DB.getFieldByLabel(lang1, "字表來源");
                        if (!TextUtils.isEmpty(book)) {
                            books.append(book).append("<br>");
                        }
                    }
                    lang0 = lang1;
                }
                reading.append("</tbody></table>");
                reading.append(books);
                readingText.append(HtmlCompat.fromHtml(books.toString(), HtmlCompat.FROM_HTML_MODE_COMPACT));
                cursor.moveToPosition(pos);
                return App.copyHTML(readingText.toString().trim(), reading.toString().trim());
            });
            item = menu.findItem(R.id.menu_item_search_homophone);
            final String menu_ipa;
            if (lang.contentEquals(BA)) menu_ipa = BaiSha.display(ipa.replaceAll("\\([^()]*?\\)$", "").trim());
            else menu_ipa = ipa.replaceAll("\\([^()]*?\\)", "").replaceAll("[/〚].*$","").replace("*", "").trim();
            item.setTitle(Pref.getString(R.string.search_homophone, menu_ipa));
            item.setOnMenuItemClickListener(i->{
                DictFragment dictFragment = ((MainActivity) v.getContext()).getDictionaryFragment();
                dictFragment.setType(1);
                dictFragment.refresh(menu_ipa, lang);
                return true;
            });
            item = menu.findItem(R.id.menu_item_copy_hz);
            item.setTitle(Pref.getString(R.string.copy_hz, hz));
            item.setOnMenuItemClickListener(i -> App.copyText(hz));
            String dict = DB.getDictName(lang);
            item = menu.findItem(R.id.menu_item_dict_links);
            if (!TextUtils.isEmpty(dict)) {
                item.setTitle(dict);
                item.setIntent(getDictIntent(lang, hz));
                item.setVisible(true);
            } else {
                item.setVisible(false);
            }
            item = menu.findItem(R.id.menu_item_dict_zdic);
            item.setIntent(getLinkIntent("https://zdic.net/hans/%s", hz));
            item = menu.findItem(R.id.menu_item_dict_zisea);
            item.setIntent(getLinkIntent("http://zisea.com/zscontent.asp?uni=%2$s", hz));
            item = menu.findItem(R.id.menu_item_dict_moedict);
            item.setIntent(getLinkIntent("https://www.moedict.tw/%s", hz));
            item = menu.findItem(R.id.menu_item_dict_zitools);
            item.setIntent(getLinkIntent("https://zi.tools/zi/%s", hz));
            item = menu.findItem(R.id.menu_item_dict_ccamc);
            item.setIntent(getLinkIntent("http://www.ccamc.co/cjkv.php?cjkv=%s", hz));
            item = menu.findItem(R.id.menu_item_dict_unihan);
            item.setIntent(getLinkIntent("https://www.unicode.org/cgi-bin/GetUnihanData.pl?codepoint=%s", hz));
            item = menu.findItem(R.id.menu_item_dict_chise);
            item.setIntent(getLinkIntent("https://www.chise.org/est/view/character/%s", hz));
            item = menu.findItem(R.id.menu_item_dict_kangxi);
            item.setIntent(getLinkIntent("https://kangxizidian.com/kxhans/%s", hz));
            String comment = getResult(String.format("select comment from user.favorite where hz = '%s'", hz));
            item = menu.findItem(R.id.menu_item_favorite);
            if (comment != null) {
                item.setTitle(R.string.favorite_view_or_edit);
            } else {
                item.setTitle(R.string.favorite_add);
            }
            item.setTitle(String.format(Objects.requireNonNull(item.getTitle()).toString(), hz));
            item.setOnMenuItemClickListener(i -> {
                if (TextUtils.isEmpty(comment)) {
                    FavoriteDialogs.add(hz, lang + ":");
                } else {
                    FavoriteDialogs.view(hz, comment);
                }
                return true;
            });
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                for (int i = 0; i < menu.size(); i++) {
                    MenuItem item1 = menu.getItem(i);
                    CharSequence title = item1.getTitle();
                    if (!TextUtils.isEmpty(title)) {
                        SpannableString span = new SpannableString(title);
                        span.setSpan(new TypefaceSpan(FontUtil.getDictTypeface()), 0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                        item1.setTitle(span);
                    }
                }
            }
            popupMenu.show();
        }
    }

    public ResultAdapter(boolean isMainPage) {
        super();
        this.isMainPage = isMainPage;
    }

    public void changeCursor(Cursor cursor) {
        if (mCursor != null) mCursor.close();
        if (cursor != null) cursor.moveToFirst();
        mCursor = cursor;
        notifyDataSetChanged();
    }

    // Create new views (invoked by the layout manager)
    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(ViewGroup viewGroup, int viewType) {
        // Create a new view, which defines the UI of the list item
        View view = LayoutInflater.from(viewGroup.getContext())
                .inflate(R.layout.result_item, viewGroup, false);

        return new ViewHolder(view);
    }

    // Replace the contents of a view (invoked by the layout manager)
    @Override
    public void onBindViewHolder(@NonNull ViewHolder viewHolder, final int position) {

        // Get element from your dataset at this position and replace the
        // contents of the view with that element
        if (mCursor != null) mCursor.moveToPosition(position);
        viewHolder.set(mCursor, isMainPage);
    }

    // Return the size of your dataset (invoked by the layout manager)
    @Override
    public int getItemCount() {
        if (mCursor == null || mCursor.getCount() == 0) return 1;
        return mCursor.getCount();
    }

    public Cursor getCursor() {
        return mCursor;
    }
}
