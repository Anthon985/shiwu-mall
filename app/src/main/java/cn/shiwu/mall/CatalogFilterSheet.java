package cn.shiwu.mall;

import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import static cn.shiwu.mall.Ui.*;

final class CatalogFilterSheet {
    private static final String[] GROUPS={"商品分类","价格区间","店铺"};
    private static final int PRICE_GROUP=1;
    private final MainActivity ui;
    private final List<String> categories,storeKeys,storeNames;
    private final List<LinearLayout> sections=new ArrayList<>();
    private final List<TextView> navigation=new ArrayList<>();
    private final List<TextView> categoryOptions=new ArrayList<>(),priceOptions=new ArrayList<>(),storeOptions=new ArrayList<>();
    private String category,store;
    private int preset;
    private ScrollView optionsScroll;
    private EditText minimum,maximum;
    private TextView error;
    private boolean updatingPrices;

    CatalogFilterSheet(MainActivity ui,Catalog.Filters filters,List<String> categories,Map<String,String> stores){
        this.ui=ui;
        this.categories=categories;
        storeKeys=new ArrayList<>(stores.keySet());
        storeNames=new ArrayList<>(stores.values());
        storeNames.add(0,"全部店铺");
        category=filters.category();
        store=filters.store();
        preset=filters.price().preset();
        minimum=priceInput("最低价",filters.price().min());
        maximum=priceInput("最高价",filters.price().max());
        minimum.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        maximum.setImeOptions(EditorInfo.IME_ACTION_DONE);
        maximum.setOnEditorActionListener((view,action,event)->{
            if(action!=EditorInfo.IME_ACTION_DONE)return false;
            hideKeyboard();
            return true;
        });
    }

    void show(Consumer<Catalog.Filters> apply){
        var box=ui.col();
        box.setFocusableInTouchMode(true);
        var header=ui.add(box,ui.inset(ui.row(),12,5));
        ui.add(header,new View(ui),52,48,0);
        var title=ui.flex(header,ui.center(ui.title("全部筛选")));
        title.setAccessibilityHeading(true);
        ui.add(header,ui.link("关闭",()->ui.sheet.dismiss()),52,48,0);
        ui.line(box);

        var columns=ui.add(box,ui.row(),FULL,0,1);
        var sidebar=ui.add(columns,new ScrollView(ui),88,FULL,0);
        sidebar.setBackgroundColor(SOFT);
        sidebar.setVerticalScrollBarEnabled(false);
        var tabs=ui.inset(ui.col(),6,8);
        sidebar.addView(tabs);
        for(int i=0;i<GROUPS.length;i++){
            int group=i;
            navigation.add(ui.add(tabs,ui.pill(GROUPS[i],false,()->jumpTo(group)),FULL,52,0));
            ui.gap(tabs,3);
        }

        optionsScroll=ui.add(columns,new ScrollView(ui),0,FULL,1);
        var options=ui.inset(ui.col(),12,12);
        optionsScroll.addView(options);
        addOptions(addSection(options,0),categories,categoryOptions,index->{
            category=categories.get(index);updateChoices();
        });
        var prices=addSection(options,PRICE_GROUP);
        addOptions(prices,List.of(Catalog.PRICE_LABELS),priceOptions,index->{
            setPricePreset(index);hideKeyboard();
        });
        ui.gap(prices,4);
        ui.add(prices,ui.hint("自定义价格（元）"));
        ui.gap(prices,8);
        var bounds=ui.add(prices,ui.row());
        ui.add(bounds,minimum,0,48,1);
        ui.add(bounds,ui.center(ui.hint("至")),24,48,0);
        ui.add(bounds,maximum,0,48,1);
        ui.gap(prices,10);
        addOptions(addSection(options,2),storeNames,storeOptions,index->{
            store=index==0?"":storeKeys.get(index-1);updateChoices();
        });

        ui.line(box);
        error=ui.add(box,ui.inset(ui.text("",12,RED,false),12,6));
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        error.setVisibility(View.GONE);
        var footer=ui.add(box,ui.inset(ui.row(),12,10));
        ui.add(footer,ui.button("清空选择",false,()->{
            category=Catalog.ALL;store="";setPricePreset(0);hideKeyboard();
        }),0,AUTO,1);
        ui.gap(footer,10);
        ui.add(footer,ui.button("确定",true,()->confirm(apply)),0,AUTO,1);
        updateChoices();
        highlightGroup(0);
        box.requestFocus();
        ui.showSheet(box,610,true);
    }

    private LinearLayout addSection(LinearLayout options,int index){
        var section=ui.add(options,ui.col());
        sections.add(section);
        if(index>0){ui.line(section);ui.gap(section,14);}
        var heading=ui.add(section,ui.title(GROUPS[index]));
        heading.setAccessibilityHeading(true);
        ui.gap(section,10);
        return section;
    }

    private void addOptions(LinearLayout section,List<String> labels,List<TextView> views,IntConsumer choose){
        for(int i=0;i<labels.size();i+=2){
            var row=ui.add(section,ui.row());
            for(int j=i;j<Math.min(i+2,labels.size());j++){
                if(j>i)ui.gap(row,8);
                int index=j;
                var option=ui.pill(labels.get(j),false,()->choose.accept(index));
                option.setPadding(ui.dp(5),ui.dp(6),ui.dp(5),ui.dp(6));
                option.setMinHeight(ui.dp(46));
                option.setMaxLines(2);
                option.setEllipsize(android.text.TextUtils.TruncateAt.END);
                views.add(ui.add(row,option,0,AUTO,1));
            }
            if(i+1==labels.size()){ui.gap(row,8);ui.add(row,new View(ui),0,1,1);}
            ui.gap(section,8);
        }
    }

    private void jumpTo(int group){
        optionsScroll.smoothScrollTo(0,sections.get(group).getTop());
        highlightGroup(group);
    }

    private void highlightGroup(int group){
        for(int i=0;i<navigation.size();i++)style(navigation.get(i),i==group,SOFT);
    }

    private EditText priceInput(String label,long value){
        var field=ui.inset(new EditText(ui),8,0);
        field.setTextSize(14);field.setTextColor(INK);field.setHintTextColor(MUTED);
        field.setSingleLine();field.setHint(label);
        field.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10)});
        field.setBackground(ui.shape(SOFT,10,LINE));
        if(value!=Catalog.NO_LIMIT)field.setText(Ui.money(value).substring(1));
        field.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable text){
                if(updatingPrices)return;
                preset=0;clearError();updateChoices();
            }
        });
        return field;
    }

    private boolean hasCustomPrice(){
        return minimum.length()>0||maximum.length()>0;
    }

    private void setPricePreset(int index){
        updatingPrices=true;
        minimum.setText("");maximum.setText("");
        updatingPrices=false;
        preset=index;clearError();updateChoices();
    }

    private void updateChoices(){
        select(categoryOptions,categories.indexOf(category));
        select(priceOptions,hasCustomPrice()?-1:preset);
        select(storeOptions,store.isEmpty()?0:storeKeys.indexOf(store)+1);
    }

    private void select(List<TextView> options,int selected){
        for(int i=0;i<options.size();i++)style(options.get(i),i==selected,SOFT);
    }

    private void style(TextView option,boolean selected,int idle){
        option.setSelected(selected);
        option.setTextColor(selected?BLUE:MUTED);
        option.setTypeface(selected?ui.bold:ui.regular);
        option.setBackground(ui.shape(selected?TINT:idle,10,selected?LINE:0));
    }

    private void hideKeyboard(){
        ui.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(minimum.getWindowToken(),0);
        minimum.clearFocus();maximum.clearFocus();
    }

    private void clearError(){error.setVisibility(View.GONE);}

    private void confirm(Consumer<Catalog.Filters> apply){
        long min,max;
        try{
            min=Catalog.PriceRange.parseAmount(minimum.getText().toString());
            max=Catalog.PriceRange.parseAmount(maximum.getText().toString());
            if(min!=Catalog.NO_LIMIT&&max!=Catalog.NO_LIMIT&&min>max)
                throw new IllegalArgumentException("最低价不能高于最高价");
        }catch(IllegalArgumentException invalid){
            error.setText(invalid.getMessage());error.setVisibility(View.VISIBLE);
            jumpTo(PRICE_GROUP);
            return;
        }
        hideKeyboard();
        ui.sheet.dismiss();
        apply.accept(new Catalog.Filters(category,store,new Catalog.PriceRange(preset,min,max)));
    }
}
