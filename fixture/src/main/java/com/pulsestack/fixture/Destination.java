package com.pulsestack.fixture;
import android.app.*;import android.os.*;import android.widget.*;
public class Destination extends Activity { @Override public void onCreate(Bundle b){super.onCreate(b);TextView t=new TextView(this);t.setText(getIntent().getStringExtra("marker"));t.setTextSize(24);setContentView(t);} }