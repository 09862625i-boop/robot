package com.whatsapp.voipcalling;
import android.app.*; import android.os.*; import android.widget.*;
public class VoipActivityV2 extends Activity { public static VoipActivityV2 me;
 protected void onCreate(Bundle b){ super.onCreate(b); me=this; boolean btn=getIntent().getBooleanExtra("btn",false); ImageButton t=new ImageButton(this); t.setImageResource(android.R.drawable.ic_delete); t.setContentDescription(btn?"ניתוק השיחה":"x"); t.setOnClickListener(v->{ android.util.Log.i("FAKE","BUTTON"); finish();}); setContentView(t);
  if(getIntent().getBooleanExtra("out",false)) com.whatsapp.R1.post(this,"out"); }
 protected void onDestroy(){ super.onDestroy(); me=null; } }
