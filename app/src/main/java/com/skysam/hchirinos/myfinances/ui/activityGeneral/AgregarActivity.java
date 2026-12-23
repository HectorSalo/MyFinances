package com.skysam.hchirinos.myfinances.ui.activityGeneral;

import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import android.view.MenuItem;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.skysam.hchirinos.myfinances.R;
import com.skysam.hchirinos.myfinances.common.utils.InsetsUtils;
import com.skysam.hchirinos.myfinances.common.utils.Constants;
import com.skysam.hchirinos.myfinances.ahorrosModule.ui.AgregarAhorroFragment;
import com.skysam.hchirinos.myfinances.deudasModule.ui.AgregarDeudaFragment;
import com.skysam.hchirinos.myfinances.gastosModule.ui.AgregarGastoFragment;
import com.skysam.hchirinos.myfinances.ingresosModule.ui.AgregarIngresoFragment;
import com.skysam.hchirinos.myfinances.prestamosModule.ui.AgregarPrestamoFragment;

import java.util.Objects;

public class AgregarActivity extends AppCompatActivity {

    private AlertDialog dialogoSalir;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_agregar);
        InsetsUtils.aplicar(this, null, true);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        Objects.requireNonNull(getSupportActionBar()).setDisplayHomeAsUpEnabled(true);

        OnBackPressedCallback callback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                confirmarSalir();
            }
        };

        getOnBackPressedDispatcher().addCallback(this, callback);

        AgregarIngresoFragment agregarIngresoFragment = new AgregarIngresoFragment();
        AgregarAhorroFragment agregarAhorroFragment = new AgregarAhorroFragment();
        AgregarPrestamoFragment agregarPrestamoFragment = new AgregarPrestamoFragment();
        AgregarGastoFragment agregarGastoFragment = new AgregarGastoFragment();
        AgregarDeudaFragment agregarDeudaFragment = new AgregarDeudaFragment();

        String concepto = getIntent().getStringExtra(Constants.BD_CONCEPTO);
        double monto = getIntent().getDoubleExtra(Constants.BD_MONTO, 0);
        int cantidadItems = getIntent().getIntExtra("cantidadItems", -1);
        String idItem = getIntent().getStringExtra("idItem");
        String idLista = getIntent().getStringExtra("idLista");

        int opcionAgregar = getIntent().getIntExtra("agregar", 0);
        switch (opcionAgregar) {
            case 0:
                if (savedInstanceState == null) getSupportFragmentManager().beginTransaction().add(R.id.agregar_container_fragment, agregarIngresoFragment).commit();
                getSupportActionBar().setTitle("Agregar un Ingreso Fijo");
                break;
            case 1:
                if (savedInstanceState == null) getSupportFragmentManager().beginTransaction().add(R.id.agregar_container_fragment, agregarAhorroFragment).commit();
                getSupportActionBar().setTitle("Agregar Ahorro");
                break;
            case 2:
                if (savedInstanceState == null) getSupportFragmentManager().beginTransaction().add(R.id.agregar_container_fragment, agregarPrestamoFragment).commit();
                getSupportActionBar().setTitle("Agregar un Préstamo Realizado");
                break;
            case 3:
                if (concepto != null) {
                    Bundle bundleFragment = new Bundle();
                    bundleFragment.putString(Constants.BD_CONCEPTO, concepto);
                    bundleFragment.putDouble(Constants.BD_MONTO, monto);
                    bundleFragment.putString("idLista", idLista);
                    bundleFragment.putString("idItem", idItem);
                    bundleFragment.putInt("cantidadItems", cantidadItems);
                    agregarGastoFragment.setArguments(bundleFragment);
                }
                if (savedInstanceState == null) getSupportFragmentManager().beginTransaction().add(R.id.agregar_container_fragment, agregarGastoFragment).commit();
                getSupportActionBar().setTitle("Agregar un Gasto");
                break;
            case 4:
                if (savedInstanceState == null) getSupportFragmentManager().beginTransaction().add(R.id.agregar_container_fragment, agregarDeudaFragment).commit();
                getSupportActionBar().setTitle("Agregar una Deuda");
                break;
            default:
                break;
        }

    }

    private void confirmarSalir() {
        if (dialogoSalir != null && dialogoSalir.isShowing()) return;
        final AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("¿Desea salir?");
        builder.setMessage("Se perderá la información no almacenada.");
        dialogoSalir = builder.setPositiveButton("Salir", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                finish();
            }
        })
                .setNegativeButton("NO", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {

                    }
                }).show();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            // Respond to the action bar's Up/Home button
            case android.R.id.home:
                confirmarSalir();
                return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        if (dialogoSalir != null) {
            dialogoSalir.dismiss();
        }
        super.onDestroy();
    }
}
