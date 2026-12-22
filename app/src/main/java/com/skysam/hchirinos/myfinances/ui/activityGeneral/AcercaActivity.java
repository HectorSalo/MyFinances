package com.skysam.hchirinos.myfinances.ui.activityGeneral;


import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.skysam.hchirinos.myfinances.R;
import com.skysam.hchirinos.myfinances.common.utils.InsetsUtils;

public class AcercaActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_acerca);
        InsetsUtils.aplicar(this, null, false, false);
    }
}
