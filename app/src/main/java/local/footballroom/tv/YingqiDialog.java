package local.footballroom.tv;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.*;
import android.widget.*;
import static local.footballroom.tv.TvDesign.*;

final class YingqiDialog extends Dialog {
    private final TextView heading;
    private final ListView list;
    private final android.util.SparseArray<Button> buttons=new android.util.SparseArray<>();
    private int d(int value) { return dp(getContext(),value); }

    static StateListDrawable choice(Context c) {
        StateListDrawable bg=new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused},surface(c,FOCUS,ACCENT,11,2));
        bg.addState(new int[]{android.R.attr.state_pressed},surface(c,FOCUS,ACCENT,11,2));
        bg.addState(new int[]{android.R.attr.state_checked},surface(c,SELECTED,ACCENT,11,1));
        bg.addState(new int[]{},surface(c,BG,BORDER,11,1));
        return bg;
    }

    static CheckedTextView entry(Context c) {
        CheckedTextView item=new CheckedTextView(c);
        item.setCheckMarkDrawable(null);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(c,14),dp(c,10),dp(c,14),dp(c,10));
        item.setTextSize(16);
        item.setMinHeight(dp(c,46));
        item.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{ACCENT,TEXT}));
        item.setBackground(choice(c));
        return item;
    }

    private void style(View v) {
        if (v instanceof EditText) {
            EditText f=(EditText)v;
            f.setTextColor(TEXT);
            f.setHintTextColor(MUTED);
            f.setTextSize(16);
            f.setBackground(choice(getContext()));
            f.setPadding(d(14),d(12),d(14),d(12));
        } else if (v instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)v;
            for (int i=0;i<g.getChildCount();i++) style(g.getChildAt(i));
        }
    }

    private YingqiDialog(Builder b) {
        super(b.context,android.R.style.Theme_Material_Dialog_NoActionBar);
        Context c=b.context;
        Window w=getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setDimAmount(.58f);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        int cap=Math.min(d(560),c.getResources().getDisplayMetrics().widthPixels-d(32));
        LinearLayout panel=new LinearLayout(c){
            @Override protected void onMeasure(int width,int height) {
                int limit=Math.min(MeasureSpec.getSize(height),getResources().getDisplayMetrics().heightPixels-d(32));
                super.onMeasure(width,MeasureSpec.makeMeasureSpec(limit,MeasureSpec.AT_MOST));
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(surface(c,PANEL,BORDER,22,1));
        panel.setPadding(d(20),d(18),d(20),d(18));
        LinearLayout top=new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon=new ImageView(c);
        icon.setImageResource(R.drawable.yingqi_mark);
        top.addView(icon,d(29),d(29));
        heading=text(c,"",19,TEXT);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setMaxLines(2);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.setPadding(d(10),0,0,0);
        heading.setText(b.title==null?c.getString(R.string.app_name):b.title);
        top.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        top.setPadding(0,0,0,d(15));
        panel.addView(top);
        list=new ListView(c);
        if (b.adapter!=null) {
            if (b.listHeader!=null) panel.addView(b.listHeader,new LinearLayout.LayoutParams(-1,-2));
            list.setDivider(new ColorDrawable(Color.TRANSPARENT));
            list.setDividerHeight(d(5));
            list.setChoiceMode(b.mode);
            list.setSelector(new ColorDrawable(Color.TRANSPARENT));
            list.setDrawSelectorOnTop(false);
            list.setVerticalScrollBarEnabled(false);
            list.setAdapter(new BaseAdapter(){
                public int getCount(){return b.adapter.getCount();}
                public Object getItem(int i){return b.adapter.getItem(i);}
                public long getItemId(int i){return i;}
                @Override public void registerDataSetObserver(android.database.DataSetObserver o){b.adapter.registerDataSetObserver(o);}
                @Override public void unregisterDataSetObserver(android.database.DataSetObserver o){b.adapter.unregisterDataSetObserver(o);}
                public View getView(int i,View old,ViewGroup parent) {
                    CheckedTextView row=old==null?entry(c):(CheckedTextView)old;
                    row.setText(String.valueOf(getItem(i)));
                    row.setLayoutParams(new AbsListView.LayoutParams(-1,-2));
                    StateListDrawable bg=new StateListDrawable();
                    bg.addState(new int[]{android.R.attr.state_selected},surface(c,FOCUS,ACCENT,12,2));
                    bg.addState(new int[]{android.R.attr.state_pressed},surface(c,FOCUS,ACCENT,12,2));
                    bg.addState(new int[]{android.R.attr.state_checked},surface(c,SELECTED,BORDER,12,1));
                    bg.addState(new int[]{},surface(c,BG,0,12,0));
                    row.setBackground(bg);
                    if (b.mode!=0) {
                        StateListDrawable mark=new StateListDrawable();
                        mark.addState(new int[]{android.R.attr.state_checked},c.getDrawable(R.drawable.yq_tick));
                        row.setCheckMarkDrawable(mark);
                        row.setCheckMarkTintList(ColorStateList.valueOf(ACCENT));
                    }
                    return row;
                }
            });
            if (b.checked!=null) for(int i=0;i<b.checked.length;i++) list.setItemChecked(i,b.checked[i]);
            if (b.index>=0) {list.setItemChecked(b.index,true);list.setSelection(b.index);}
            list.setOnItemClickListener((a,v,i,id)->{
                if (b.multi!=null) b.multi.onClick(this,i,list.isItemChecked(i));
                else if (b.click!=null) {
                    if (b.mode==0) dismiss();
                    b.click.onClick(this,i);
                }
            });
            panel.addView(list,new LinearLayout.LayoutParams(-1,-2,1));
        } else {
            LinearLayout content=new LinearLayout(c);
            content.setOrientation(LinearLayout.VERTICAL);
            if (b.message!=null) {
                TextView message=text(c,b.message.toString(),16,MUTED);
                message.setLineSpacing(d(4),1);
                message.setPadding(d(3),d(4),d(3),d(10));
                content.addView(message);
            }
            if (b.view!=null) {
                style(b.view);
                content.addView(b.view,-1,-2);
            }
            View body;
            if (b.view instanceof ScrollView && b.message==null) {
                content.removeView(b.view);
                body=b.view;
            } else {
                ScrollView scroll=new ScrollView(c);
                scroll.addView(content);
                body=scroll;
            }
            panel.addView(body,new LinearLayout.LayoutParams(-1,-2,1));
        }
        if (b.labels.size()>0) {
            LinearLayout footer=new LinearLayout(c);
            footer.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
            footer.setPadding(0,d(14),0,0);
            for (int key:new int[]{BUTTON_NEUTRAL,BUTTON_NEGATIVE,BUTTON_POSITIVE}) {
                if (b.labels.get(key)==null) continue;
                Button action=new Button(c);
                action.setText(b.labels.get(key));
                action.setTextColor(key==BUTTON_POSITIVE?ACCENT:TEXT);
                TvDesign.styleAction(action);
                action.setAllCaps(false);
                action.setMinWidth(0); action.setMinimumWidth(0);
                action.setBackground(choice(c));
                action.setPadding(d(9),0,d(9),0);
                action.setOnClickListener(v->{
                    OnClickListener fn=b.actions.get(key);
                    if (fn!=null) fn.onClick(this,key);
                    dismiss();
                });
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(Math.min(d(124),(cap-d(56))/b.labels.size()),d(42));
                if (footer.getChildCount()>0) lp.leftMargin=d(7);
                footer.addView(action,lp);
                buttons.put(key,action);
            }
            panel.addView(footer);
        }
        setContentView(panel);
        w.setLayout(cap,-2);
        setCanceledOnTouchOutside(true);
        if (b.dismiss!=null) setOnDismissListener(b.dismiss);
    }

    @Override public void setTitle(CharSequence title) { if (heading!=null) heading.setText(title); }
    Button getButton(int key) {return buttons.get(key);}
    ListView getListView(){return list;}

    static final class Builder {
        final Context context;
        CharSequence title,message;
        View view,listHeader;
        ListAdapter adapter;
        int index=-1,mode;
        boolean[] checked;
        OnClickListener click;
        OnMultiChoiceClickListener multi;
        OnDismissListener dismiss;
        final android.util.SparseArray<CharSequence> labels=new android.util.SparseArray<>();
        final android.util.SparseArray<OnClickListener> actions=new android.util.SparseArray<>();
        Builder(Context c){context=c;}
        Builder setTitle(CharSequence value){title=value;return this;}
        Builder setTitle(int value){return setTitle(context.getString(value));}
        Builder setMessage(CharSequence value){message=value;return this;}
        Builder setView(View v){view=v;return this;}
        Builder setListHeader(View v){listHeader=v;return this;}
        Builder setAdapter(ListAdapter a,OnClickListener listener){adapter=a;click=listener;return this;}
        Builder setItems(CharSequence[] items,OnClickListener listener){
            return setAdapter(new ArrayAdapter<>(context,0,items),listener);
        }
        Builder setSingleChoiceItems(CharSequence[] items,int pos,OnClickListener listener){
            return setSingleChoiceItems(new ArrayAdapter<>(context,0,items),pos,listener);
        }
        Builder setSingleChoiceItems(ListAdapter items,int pos,OnClickListener listener){
            mode=ListView.CHOICE_MODE_SINGLE; index=pos; return setAdapter(items,listener);
        }
        Builder setMultiChoiceItems(CharSequence[] items,boolean[] values,OnMultiChoiceClickListener listener){
            mode=ListView.CHOICE_MODE_MULTIPLE; checked=values; multi=listener; return setItems(items,null);
        }
        Builder action(int key,CharSequence name,OnClickListener fn){labels.put(key,name);actions.put(key,fn);return this;}
        Builder setPositiveButton(CharSequence name,OnClickListener fn){return action(BUTTON_POSITIVE,name,fn);}
        Builder setNegativeButton(CharSequence name,OnClickListener fn){return action(BUTTON_NEGATIVE,name,fn);}
        Builder setNeutralButton(CharSequence name,OnClickListener fn){return action(BUTTON_NEUTRAL,name,fn);}
        Builder setOnDismissListener(OnDismissListener fn){dismiss=fn;return this;}
        YingqiDialog create(){return new YingqiDialog(this);}
        YingqiDialog show(){YingqiDialog d=create();d.show();return d;}
    }
}
