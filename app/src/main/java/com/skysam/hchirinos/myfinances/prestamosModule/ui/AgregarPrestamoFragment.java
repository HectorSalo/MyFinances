package com.skysam.hchirinos.myfinances.prestamosModule.ui;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.Toast;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.FirebaseFirestore;
import com.skysam.hchirinos.myfinances.R;
import com.skysam.hchirinos.myfinances.common.model.firebase.Auth;
import com.skysam.hchirinos.myfinances.common.utils.Constants;
import com.skysam.hchirinos.myfinances.common.utils.GuardadoViewModel;

import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static androidx.constraintlayout.widget.Constraints.TAG;

public class AgregarPrestamoFragment extends Fragment {

    private TextInputEditText etDestinatario, etMonto;
    private TextInputLayout etDestinatarioLayout, etMontoLayout;
    private String destinatario;
    private double monto;
    private RadioButton rbDolar;
    private ProgressBar progressBar;
    private Button btnGuardar;
    private GuardadoViewModel guardado;

    public AgregarPrestamoFragment() {
        // Required empty public constructor
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        // Inflate the layout for this fragment
        return inflater.inflate(R.layout.fragment_agregar_prestamo, container, false);
    }

    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        etDestinatario = view.findViewById(R.id.et_destinatario);
        etDestinatarioLayout = view.findViewById(R.id.outlined_destinatario);
        etMonto = view.findViewById(R.id.et_monto);
        etMontoLayout = view.findViewById(R.id.outlined_monto);
        rbDolar = view.findViewById(R.id.radioButton_dolares);

        progressBar = view.findViewById(R.id.progressBar_agregar_prestamo);

        rbDolar.setChecked(true);


        btnGuardar = view.findViewById(R.id.button_guardar);
        btnGuardar.setOnClickListener(view1 -> validarDatos());

        guardado = new ViewModelProvider(this).get(GuardadoViewModel.class);
        guardado.getEstado().observe(getViewLifecycleOwner(), this::mostrarEstado);
    }

    private void mostrarEstado(GuardadoViewModel.Estado estado) {
        switch (estado.getTipo()) {
            case GUARDANDO:
                habilitarControles(false);
                break;
            case INACTIVO:
                habilitarControles(true);
                break;
            case ERROR:
                Toast.makeText(getContext(), estado.getMensaje(), Toast.LENGTH_SHORT).show();
                guardado.errorMostrado();
                break;
            case COMPLETADO:
                progressBar.setVisibility(View.GONE);
                requireActivity().finish();
                break;
        }
    }

    private void habilitarControles(boolean habilitar) {
        progressBar.setVisibility(habilitar ? View.GONE : View.VISIBLE);
        etDestinatarioLayout.setEnabled(habilitar);
        etMontoLayout.setEnabled(habilitar);
        btnGuardar.setEnabled(habilitar);
    }

    private void validarDatos() {
        etDestinatarioLayout.setError(null);
        etMontoLayout.setError(null);
        destinatario = etDestinatario.getText().toString();
        String montoS = etMonto.getText().toString();
        boolean destinatarioValido;
        boolean montovalido;

        if (!destinatario.isEmpty()) {
            destinatarioValido = true;
        } else {
            destinatarioValido = false;
            etDestinatarioLayout.setError("Campo obligatorio");
        }
        if (!montoS.isEmpty()) {
            monto = Double.parseDouble(montoS);
            if (monto > 0) {
                montovalido = true;
            } else {
                montovalido = false;
                etMontoLayout.setError("El monto debe ser mayor a cero");
            }
        } else {
            montovalido = false;
            etMontoLayout.setError("Campo obligatorio");
        }


        if (montovalido && destinatarioValido) {
            guardarDatos();
        }
    }


    private void guardarDatos() {
        if (!guardado.iniciar()) return;
        Date fechaIngreso = guardado.getFechaIngreso();
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(fechaIngreso);
        int mes = calendar.get(Calendar.MONTH);
        int year = calendar.get(Calendar.YEAR);
        boolean dolar;

        dolar = rbDolar.isChecked();

        Map<String, Object> docData = new HashMap<>();
        docData.put(Constants.BD_CONCEPTO, destinatario);
        docData.put(Constants.BD_MONTO, monto);
        docData.put(Constants.BD_FECHA_INGRESO, fechaIngreso);
        docData.put(Constants.BD_DOLAR, dolar);

        FirebaseFirestore db = FirebaseFirestore.getInstance();

        for (int j = mes; j < 12; j++) {
            final int finalJ = j;
            db.collection(Constants.BD_PRESTAMOS).document(Auth.INSTANCE.uidCurrentUser())
                    .collection(year + "-" + j).document(String.valueOf(fechaIngreso.getTime()))
                    .set(docData)
                    .addOnSuccessListener(aVoid -> {
                        Log.d(TAG, "DocumentSnapshot written succesfully");
                        if (finalJ == 11) {
                            guardado.completar();
                        }
                    })
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Error adding document", e);
                        guardado.fallar("Error al guardar. Intente nuevamente");
                    });
        }
    }
}
