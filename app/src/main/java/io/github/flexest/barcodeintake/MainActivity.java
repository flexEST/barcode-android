package io.github.flexest.barcodeintake;

import android.Manifest;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Bundle;
import android.text.*;
import android.view.View;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import com.google.mlkit.vision.barcode.*;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends ComponentActivity {
    private static final int INK=0xff102726, MUTED=0xff365552;
    private final ExecutorService frames=Executors.newSingleThreadExecutor();
    private final ExecutorService writes=Executors.newSingleThreadExecutor();
    private LinearLayout list;
    private TextView summary;
    private EditText search;
    private SQLiteOpenHelper database;
    private AlertDialog camera;
    private ProcessCameraProvider provider;
    private BarcodeScanner scanner;
    private final ActivityResultLauncher<String> grant=registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), ok -> {
            if (ok) scan(); else note("Camera blocked. You can still enter a code.");
        });
    private final ActivityResultLauncher<String> save=registerForActivityResult(
        new ActivityResultContracts.CreateDocument("text/csv"), uri -> {
            if (uri==null) return;
            List<Item> snapshot=rows();
            writes.execute(()->{
                try (OutputStream out=getContentResolver().openOutputStream(uri,"wt")) {
                    if(out==null) throw new IOException("No output stream");
                    try(Writer w=new BufferedWriter(new OutputStreamWriter(out,StandardCharsets.UTF_8))){
                        w.write("\ufeffbarcode,item_name,quantity\r\n");
                        for(Item i:snapshot) w.write(Inventory.csvRow(i.code,i.name,i.count));
                    }
                    runOnUiThread(()->note("Exported "+snapshot.size()+" items."));
                } catch(IOException|SecurityException e){runOnUiThread(()->note("Could not save CSV."));}
            });
        });

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        database=new SQLiteOpenHelper(this,"inventory.db",null,1){
            @Override public void onCreate(SQLiteDatabase db){
                db.execSQL("CREATE TABLE item(code TEXT PRIMARY KEY NOT NULL,name TEXT NOT NULL,quantity INTEGER NOT NULL CHECK(quantity BETWEEN 1 AND 999999),updated INTEGER NOT NULL)");
            }
            @Override public void onUpgrade(SQLiteDatabase db,int old,int next){throw new IllegalStateException("Migration required");}
        };
        LinearLayout root=column(16);
        root.setBackgroundColor(0xfff2faf6);
        root.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(dp(16)+i.getSystemWindowInsetLeft(),dp(14)+i.getSystemWindowInsetTop(),dp(16)+i.getSystemWindowInsetRight(),dp(12)+i.getSystemWindowInsetBottom());
            return i;
        });
        setContentView(root); root.requestApplyInsets();
        root.addView(label("Barcode Intake",30,INK));
        root.addView(label("Stock counts · kept on this phone",14,MUTED));
        summary=label("",17,INK); root.addView(summary);
        LinearLayout controls=new LinearLayout(this); root.addView(controls);
        button(controls,"Scan",()->{
            if(ContextCompat.checkSelfPermission(this,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) scan();
            else grant.launch(Manifest.permission.CAMERA);
        });
        button(controls,"Enter code",()->manual());
        button(controls,"Export CSV",()->{
            if(rows().isEmpty()) note("Add an item first."); else save.launch("barcode-intake.csv");
        });
        search=field("Find a barcode or item");
        root.addView(search);
        ScrollView scroll=new ScrollView(this); list=column(0); scroll.addView(list);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){refresh();}
            public void afterTextChanged(Editable e){}
        });
        refresh();
    }
    private void scan(){
        if(camera!=null||isFinishing()) return;
        LinearLayout box=column(12);
        PreviewView preview=new PreviewView(this);
        preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);
        box.addView(preview,new LinearLayout.LayoutParams(-1,dp(300)));
        TextView status=label("Point at one barcode.",14,MUTED); box.addView(status);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Scan a barcode").setView(box).setNegativeButton("Cancel",null).create();
        camera=dialog; dialog.setOnDismissListener(d->{
            if(camera!=dialog) return;
            camera=null;
            if(provider!=null) provider.unbindAll();
            if(scanner!=null){scanner.close();scanner=null;}
        });
        dialog.show();
        BarcodeScanner current=BarcodeScanning.getClient(new BarcodeScannerOptions.Builder().setBarcodeFormats(
            Barcode.FORMAT_EAN_13,Barcode.FORMAT_EAN_8,Barcode.FORMAT_UPC_A,Barcode.FORMAT_UPC_E,
            Barcode.FORMAT_CODE_39,Barcode.FORMAT_CODE_128,Barcode.FORMAT_ITF,
            Barcode.FORMAT_QR_CODE,Barcode.FORMAT_DATA_MATRIX).build());
        scanner=current;
        var future=ProcessCameraProvider.getInstance(this);
        future.addListener(()->{
            if(camera!=dialog) return;
            try{
                provider=future.get();
                Preview live=new Preview.Builder().build(); live.setSurfaceProvider(preview.getSurfaceProvider());
                ImageAnalysis analysis=new ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
                analysis.setAnalyzer(frames,image->analyze(image,current,dialog,status));
                provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,live,analysis);
            } catch(Exception e){status.setText("Camera unavailable. Use Enter code instead.");}
        },ContextCompat.getMainExecutor(this));
    }
    @androidx.annotation.OptIn(markerClass=ExperimentalGetImage.class)
    private void analyze(ImageProxy proxy,BarcodeScanner current,AlertDialog dialog,TextView status){
        var media=proxy.getImage();
        if(media==null){proxy.close();return;}
        try{
            current.process(InputImage.fromMediaImage(media,proxy.getImageInfo().getRotationDegrees()))
                .addOnSuccessListener(found->{
                    if(camera!=dialog)return;
                    Set<String> codes=new LinkedHashSet<>();
                    for(Barcode b:found){
                        try{codes.add(Inventory.code(b.getRawValue()));}catch(IllegalArgumentException ignored){}
                    }
                    if(codes.size()==1){dialog.dismiss();edit(codes.iterator().next());}
                    else status.setText(codes.isEmpty()?"Point at one barcode.":"Multiple codes. Point at just one.");
                })
                .addOnCompleteListener(t->proxy.close());
        } catch(RuntimeException e){proxy.close();}
    }
    private void manual(){
        EditText value=field("Barcode"); LinearLayout box=column(18); box.addView(value);
        AlertDialog a=new AlertDialog.Builder(this).setTitle("Enter barcode").setView(box)
            .setNegativeButton("Cancel",null).setPositiveButton("Next",null).create();
        a.show(); a.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{String code=Inventory.code(value.getText().toString()); a.dismiss();edit(code);}
            catch(IllegalArgumentException e){value.setError(e.getMessage());}
        });
    }
    private void edit(String code){
        Item previous=null; for(Item i:rows()) if(i.code.equals(code)){previous=i;break;}
        Item old=previous;
        LinearLayout box=column(18);
        box.addView(label(code,16,INK));
        if(old!=null) box.addView(label("Already counted: "+old.count,14,MUTED));
        EditText name=field("Item name (optional)");
        name.setFilters(new InputFilter[]{new InputFilter.LengthFilter(160)});
        if(old!=null)name.setText(old.name);
        EditText qty=field("Quantity");qty.setInputType(InputType.TYPE_CLASS_NUMBER);qty.setText("1");qty.setSelectAllOnFocus(true);
        CheckBox replace=new CheckBox(this);replace.setText("Replace total instead of adding");
        box.addView(name);box.addView(qty);if(old!=null)box.addView(replace);
        AlertDialog a=new AlertDialog.Builder(this).setTitle(old==null?"Add item":"Update item").setView(box)
            .setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
        a.show();a.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{
                int count=Inventory.total(old==null||replace.isChecked()?0:old.count,qty.getText().toString());
                ContentValues cv=new ContentValues();
                cv.put("code",code);cv.put("name",name.getText().toString().trim());
                cv.put("quantity",count);cv.put("updated",System.currentTimeMillis());
                long id=database.getWritableDatabase().insertWithOnConflict("item",null,cv,SQLiteDatabase.CONFLICT_REPLACE);
                if(id<0){note("Could not save the item.");return;}
                a.dismiss();refresh();
            }catch(IllegalArgumentException e){qty.setError(e.getMessage());}
        });
    }
    private static final class Item {
        final String code,name; final int count;
        Item(String c,String n,int q){code=c;name=n;count=q;}
    }
    private List<Item> rows(){
        List<Item> items=new ArrayList<>();
        try(Cursor c=database.getReadableDatabase().rawQuery(
            "SELECT code,name,quantity FROM item ORDER BY updated DESC,code",null)){
            while(c.moveToNext())items.add(new Item(c.getString(0),c.getString(1),c.getInt(2)));
        }
        return items;
    }
    private void refresh(){
        List<Item> items=rows(); long units=0; for(Item i:items)units+=i.count;
        summary.setText(items.size()+" unique items  ·  "+units+" units");
        list.removeAllViews();int visible=0;
        for(Item i:items){
            if(!Inventory.matches(i.code,i.name,search.getText().toString()))continue;
            LinearLayout row=column(10);
            String title=(i.name.isEmpty()?i.code:i.name)+" × "+i.count;
            row.addView(label(title,18,INK)); if(!i.name.isEmpty())row.addView(label(i.code,13,MUTED));
            row.setOnClickListener(v->edit(i.code));row.setFocusable(true);
            row.setContentDescription(title+". Edit item");
            list.addView(row);visible++;
        }
        if(visible==0)list.addView(label(items.isEmpty()?"No items yet. Scan or enter a barcode.":"No matching items.",16,MUTED));
    }
    @Override protected void onDestroy(){
        if(camera!=null)camera.dismiss();
        frames.shutdown();writes.shutdown(); if(database!=null)database.close();
        super.onDestroy();
    }
    private void note(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout column(int padding){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);
        int p=dp(padding);l.setPadding(p,p,p,p);return l;
    }
    private TextView label(String s,int size,int color){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color); t.setPadding(0,dp(4),0,dp(4));return t;
    }
    private EditText field(String hint){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);return e;}
    private void button(LinearLayout l,String s,Runnable action){
        Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->action.run());
        l.addView(b,new LinearLayout.LayoutParams(0,-2,1f));
    }
}
