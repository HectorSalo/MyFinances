package com.skysam.hchirinos.myfinances.homeModule.ui;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.view.menu.MenuBuilder;
import androidx.core.content.ContextCompat;
import androidx.navigation.NavController;
import androidx.navigation.Navigation;
import androidx.navigation.fragment.NavHostFragment;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import com.google.android.material.bottomappbar.BottomAppBar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.navigation.NavigationView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.skysam.hchirinos.myfinances.R;
import com.skysam.hchirinos.myfinances.common.utils.InsetsUtils;
import com.skysam.hchirinos.myfinances.bolsadecaracas.presentation.activity.BolsaDeCaracasActivity;
import com.skysam.hchirinos.myfinances.common.utils.Constants;
import com.skysam.hchirinos.myfinances.common.utils.NotificationPermission;
import com.skysam.hchirinos.myfinances.graficosModule.ui.GraphicsActivity;
import com.skysam.hchirinos.myfinances.ui.activityGeneral.CalculadoraActivity;
import com.skysam.hchirinos.myfinances.ajustesModule.ui.SettingsActivity;
import com.skysam.hchirinos.myfinances.ui.activityGeneral.AgregarActivity;
import com.skysam.hchirinos.myfinances.listaGastosModule.ui.ListaPendientesListActivity;

import uk.co.deanwild.materialshowcaseview.MaterialShowcaseView;

public class HomeActivity extends AppCompatActivity implements View.OnClickListener {

    private BottomSheetDialog bottomSheetDialog;
    private BottomAppBar bottomAppBar;
    private FloatingActionButton floatingActionButton;
    private NavController navController;
    private int agregar;

    private final ActivityResultLauncher<String> solicitarNotificaciones =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted) {
                    Toast.makeText(this, R.string.notificaciones_permiso_rechazado, Toast.LENGTH_LONG).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        InsetsUtils.aplicar(this);

        bottomAppBar = findViewById(R.id.bottomAppBar);
        setSupportActionBar(bottomAppBar);

        NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager().findFragmentById(R.id.nav_host_fragment);
        if (navHostFragment != null) {
            navController = navHostFragment.getNavController();
        }

        agregar = 0;

        floatingActionButton = findViewById(R.id.fab);
        floatingActionButton.setOnClickListener(v -> {
            Intent intent = new Intent(getApplicationContext(), AgregarActivity.class);
            switch (agregar) {
                case 0:
                    escogerOpcionAgregar();
                    break;
                case 1:
                    intent.putExtra("agregar", 0);
                    startActivity(intent);
                    break;
                case 2:
                    intent.putExtra("agregar", 1);
                    startActivity(intent);
                    break;
                case 3:
                    intent.putExtra("agregar", 2);
                    startActivity(intent);
                    break;
                case 4:
                    intent.putExtra("agregar", 3);
                    startActivity(intent);
                    break;
                case 5:
                    intent.putExtra("agregar", 4);
                    startActivity(intent);
                    break;
            }
        });

        if (NotificationPermission.INSTANCE.debeSolicitarse(this)) {
            NotificationPermission.INSTANCE.marcarSolicitada(this);
            solicitarNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }


    @SuppressLint("RestrictedApi")
    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        if (menu instanceof MenuBuilder) {
            ((MenuBuilder) menu).setOptionalIconsVisible(true);
        }
        getMenuInflater().inflate(R.menu.home_options_menu, menu);

        new Handler(Looper.myLooper()).postDelayed(() -> {
            View view = findViewById(R.id.menu_calculadora);
            configTutorial(view);
        }, 2000);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        // Handle action bar item clicks here. The action bar will
        // automatically handle clicks on the Home/Up button, so long
        // as you specify a parent activity in AndroidManifest.xml.
        switch (item.getItemId()) {
            case android.R.id.home:
                abrirBottomDrawer();
                break;
            case R.id.menu_ajustes:
                startActivity(new Intent(this, SettingsActivity.class));
                break;
            case R.id.menu_calculadora:
                startActivity(new Intent(this, CalculadoraActivity.class));
                break;
            case R.id.menu_lista_gastos:
                startActivity(new Intent(this, ListaPendientesListActivity.class));
                break;
            case R.id.menu_graphs:
                startActivity(new Intent(this, GraphicsActivity.class));
                break;
            case R.id.menu_bolsa_de_caracas:
                startActivity(new Intent(this, BolsaDeCaracasActivity.class));
                break;
            default:
                break;
        }
        return super.onOptionsItemSelected(item);
    }

    private void abrirBottomDrawer() {
        final View bootomNavigation = getLayoutInflater().inflate(R.layout.navigation_menu,null);
        bottomSheetDialog = new BottomSheetDialog(HomeActivity.this);
        bottomSheetDialog.setContentView(bootomNavigation);
        bottomSheetDialog.show();

        //this will find NavigationView from id
        NavigationView navigationView = bootomNavigation.findViewById(R.id.navigation_menu);
        navigationView.setItemIconTintList(null);

        //This will handle the onClick Action for the menu item
        navigationView.setNavigationItemSelectedListener(menuItem -> {
            int id = menuItem.getItemId();
            switch (id){
                case R.id.menu_home:
                    goHome();
                    break;
                case R.id.menu_ingresos:
                    navController.navigate(R.id.action_global_ingresosFragment);
                    bottomAppBar.setFabAlignmentMode(BottomAppBar.FAB_ALIGNMENT_MODE_END);
                    floatingActionButton.setImageResource(R.drawable.ic_add_ingreso_24);
                    agregar = 1;
                    bottomSheetDialog.dismiss();
                    break;
                case R.id.menu_ahorros:
                    navController.navigate(R.id.action_global_ahorrosFragment);
                    bottomAppBar.setFabAlignmentMode(BottomAppBar.FAB_ALIGNMENT_MODE_END);
                    floatingActionButton.setImageResource(R.drawable.ic_add_ahorro_24);
                    agregar = 2;
                    bottomSheetDialog.dismiss();
                    break;
                case R.id.menu_prestamos:
                    navController.navigate(R.id.action_global_prestamosFragment);
                    bottomAppBar.setFabAlignmentMode(BottomAppBar.FAB_ALIGNMENT_MODE_END);
                    floatingActionButton.setImageResource(R.drawable.ic_add_prestamo_24dp);
                    agregar = 3;
                    bottomSheetDialog.dismiss();
                    break;
                case R.id.menu_egresos:
                    navController.navigate(R.id.action_global_gastosFragment);
                    bottomAppBar.setFabAlignmentMode(BottomAppBar.FAB_ALIGNMENT_MODE_END);
                    floatingActionButton.setImageResource(R.drawable.ic_add_gasto_24);
                    agregar = 4;
                    bottomSheetDialog.dismiss();
                    break;
                case R.id.menu_deudas:
                    navController.navigate(R.id.action_global_deudasFragment);
                    bottomAppBar.setFabAlignmentMode(BottomAppBar.FAB_ALIGNMENT_MODE_END);
                    floatingActionButton.setImageResource(R.drawable.ic_add_deuda_24);
                    agregar = 5;
                    bottomSheetDialog.dismiss();
                    break;
            }
            return false;
        });
    }

    private void escogerOpcionAgregar() {
        final String[] items = {getResources().getString(R.string.menu_ingresos), getResources().getString(R.string.menu_ahorros), getResources().getString(R.string.menu_prestamos),
                getResources().getString(R.string.menu_egresos), getResources().getString(R.string.menu_deudas)};
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("¿Qué desea agregar?");
        builder.setItems(items, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                Intent intent = new Intent(getApplicationContext(), AgregarActivity.class);
                switch (which) {
                    case 0:
                        intent.putExtra("agregar", 0);
                        break;
                    case 1:
                        intent.putExtra("agregar", 1);
                        break;
                    case 2:
                        intent.putExtra("agregar", 2);
                        break;
                    case 3:
                        intent.putExtra("agregar", 3);
                        break;
                    case 4:
                        intent.putExtra("agregar", 4);
                        break;
                    default:
                        break;
                }
                startActivity(intent);
            }
        }).show();

    }

    public void goHome() {
        navController.navigate(R.id.action_global_containerViewPageFragment);
        bottomAppBar.setFabAlignmentMode(BottomAppBar.FAB_ALIGNMENT_MODE_CENTER);
        floatingActionButton.setImageResource(R.drawable.ic_add_36dp);
        agregar = 0;
        bottomSheetDialog.dismiss();
    }

    @Override
    public void onClick(View view) {
        floatingActionButton.setVisibility(View.GONE);
    }


    private void configTutorial(View view) {
        new MaterialShowcaseView.Builder(this)
                .setContentTextColor(ContextCompat.getColor(this, R.color.color_message_tutorial))
                .setDismissTextColor(ContextCompat.getColor(this, android.R.color.white))
                .setMaskColour(ContextCompat.getColor(this, R.color.color_background_tutorial))
                .setTarget(view)
                .setTargetTouchable(true)
                .setContentText(R.string.calc_tuto_message)
                .setDismissText(R.string.btn_tuto_ok)
                .setDismissStyle(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC))
                .singleUse(getString(R.string.calc_tuto_id))
                .setDelay(2000)
                .setFadeDuration(600)
                .setDismissOnTargetTouch(true)
                .setDismissOnTouch(false)
                .show();
    }
}
