package com.skysam.hchirinos.myfinances.gastosModule.ui;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.skysam.hchirinos.myfinances.R;
import com.skysam.hchirinos.myfinances.common.model.firebase.Auth;
import com.skysam.hchirinos.myfinances.common.utils.Constants;
import com.skysam.hchirinos.myfinances.common.utils.GuardadoViewModel;
import com.skysam.hchirinos.myfinances.common.utils.TipoPresupuesto;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static androidx.constraintlayout.widget.Constraints.TAG;


public class EditarGastoFragment extends Fragment {

    public EditarGastoFragment() {
        // Required empty public constructor
    }

    private String conceptoViejo, conceptoNuevo, idDoc;
    private double montoNuevo, montoViejo;
    private int duracionFrecuenciaViejo;
    private int yearSelected;
    private int mesSelected;
    private int mesFinal;
    private boolean mesUnico;
    private TextInputEditText etConcepto, etMonto;
    private TextInputLayout etConceptoLayout, etMontoLayout;
    private Spinner spFrecuencia;
    private RadioButton rbBs, rbDolar, rbDias, rbSemanas, rbMeses, rbEditAllMonth;
    private TextView tvFechaInicial, tvFechaFinal;
    private ProgressBar progressBar;
    private Button btnEditar;
    private ChipGroup chipGroupTipoPresupuesto;
    private GuardadoViewModel guardado;
    private boolean cargando, cargado;
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();


    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {
        // Inflate the layout for this fragment
        return inflater.inflate(R.layout.fragment_editar_gasto, container, false);
    }


    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        etConcepto = view.findViewById(R.id.et_concepto);
        etConceptoLayout = view.findViewById(R.id.outlined_concepto);
        etMonto = view.findViewById(R.id.et_monto);
        etMontoLayout = view.findViewById(R.id.outlined_monto);
        rbBs = view.findViewById(R.id.radioButton_bolivares);
        rbDolar = view.findViewById(R.id.radioButton_dolares);
        rbDias = view.findViewById(R.id.radioButton_dias);
        rbSemanas = view.findViewById(R.id.radioButton_semanas);
        rbMeses = view.findViewById(R.id.radioButton_meses);
        rbEditAllMonth = view.findViewById(R.id.rb_todos_meses);
        tvFechaInicial = view.findViewById(R.id.tv_fecha_inicial);
        tvFechaFinal = view.findViewById(R.id.tv_fecha_final);
        LinearLayout linearLayoutFrecuencia = view.findViewById(R.id.linearLayout2);
        LinearLayout linearLayoutFecha = view.findViewById(R.id.linear_periodo);
        RadioGroup radioGroupFrecuencia = view.findViewById(R.id.radioGroup3);
        RadioGroup radioGroupEditarMes = view.findViewById(R.id.radioGroup2);

        progressBar = view.findViewById(R.id.progressBar);

        idDoc = getArguments().getString("idDoc");
        mesSelected = getArguments().getInt("mes");
        yearSelected = getArguments().getInt("year");
        mesUnico = getArguments().getBoolean("mesUnico");

        spFrecuencia = view.findViewById(R.id.spinner_frecuencia);

        List<String> listaFrecuencia = Arrays.asList(getResources().getStringArray(R.array.numero_frecuencia));
        ArrayAdapter<String> adapterFrecuencia = new ArrayAdapter<>(requireContext(), R.layout.layout_spinner, listaFrecuencia);
        spFrecuencia.setAdapter(adapterFrecuencia);

        btnEditar = view.findViewById(R.id.button_editar);
        btnEditar.setOnClickListener(v -> validarDatos());

        chipGroupTipoPresupuesto = view.findViewById(R.id.chipGroup_tipo_presupuesto);

        cargando = false;
        cargado = savedInstanceState != null && savedInstanceState.getBoolean("cargado");
        if (cargado) restaurarDatos(savedInstanceState);

        if (mesUnico) {
            linearLayoutFecha.setVisibility(View.GONE);
            linearLayoutFrecuencia.setVisibility(View.GONE);
            radioGroupFrecuencia.setVisibility(View.GONE);
            if (!cargado) cargarItemUnico();
        } else {
            linearLayoutFecha.setVisibility(View.VISIBLE);
            linearLayoutFrecuencia.setVisibility(View.VISIBLE);
            radioGroupFrecuencia.setVisibility(View.VISIBLE);
            if (!cargado) cargarItemPeriodico();
        }

        radioGroupEditarMes.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.rb_mes) {
                linearLayoutFecha.setVisibility(View.GONE);
                linearLayoutFrecuencia.setVisibility(View.GONE);
                radioGroupFrecuencia.setVisibility(View.GONE);
            } else if (checkedId == R.id.rb_todos_meses) {
                linearLayoutFecha.setVisibility(View.VISIBLE);
                linearLayoutFrecuencia.setVisibility(View.VISIBLE);
                radioGroupFrecuencia.setVisibility(View.VISIBLE);
            }
        });

        guardado = new ViewModelProvider(this).get(GuardadoViewModel.class);
        guardado.getEstado().observe(getViewLifecycleOwner(), this::mostrarEstado);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (tvFechaInicial == null) return;
        outState.putBoolean("cargado", cargado);
        outState.putString("conceptoViejo", conceptoViejo);
        outState.putDouble("montoViejo", montoViejo);
        outState.putInt("duracionFrecuenciaViejo", duracionFrecuenciaViejo);
        outState.putInt("mesFinal", mesFinal);
        outState.putString("fechaInicialTexto", tvFechaInicial.getText().toString());
        outState.putString("fechaFinalTexto", tvFechaFinal.getText().toString());
    }

    private void restaurarDatos(Bundle estado) {
        conceptoViejo = estado.getString("conceptoViejo");
        montoViejo = estado.getDouble("montoViejo");
        duracionFrecuenciaViejo = estado.getInt("duracionFrecuenciaViejo");
        mesFinal = estado.getInt("mesFinal");
        tvFechaInicial.setText(estado.getString("fechaInicialTexto"));
        tvFechaFinal.setText(estado.getString("fechaFinalTexto"));
    }

    private void mostrarEstado(GuardadoViewModel.Estado estado) {
        switch (estado.getTipo()) {
            case GUARDANDO:
                habilitarControles(false);
                break;
            case INACTIVO:
                if (!cargando) habilitarControles(true);
                break;
            case ERROR:
                Toast.makeText(getContext(), estado.getMensaje(), Toast.LENGTH_SHORT).show();
                guardado.errorMostrado();
                break;
            case COMPLETADO:
                if (estado.getMensaje() != null) {
                    Toast.makeText(getContext(), estado.getMensaje(), Toast.LENGTH_SHORT).show();
                }
                progressBar.setVisibility(View.GONE);
                requireActivity().finish();
                break;
        }
    }

    private void habilitarControles(boolean habilitar) {
        progressBar.setVisibility(habilitar ? View.GONE : View.VISIBLE);
        etConceptoLayout.setEnabled(habilitar);
        etMontoLayout.setEnabled(habilitar);
        btnEditar.setEnabled(habilitar);
    }


    private void cargarItemPeriodico() {
        cargando = true;
        progressBar.setVisibility(View.VISIBLE);
        etConceptoLayout.setEnabled(false);
        etMontoLayout.setEnabled(false);
        btnEditar.setEnabled(false);

        db.collection(Constants.BD_GASTOS).document(Auth.INSTANCE.uidCurrentUser())
                .collection(yearSelected + "-" + mesSelected).document(idDoc).get().addOnCompleteListener(task -> {
            if (!isAdded() || getView() == null) return;
            cargando = false;
            if (task.isSuccessful()) {
                DocumentSnapshot document = task.getResult();
                if (document.exists()) {
                    cargado = true;

                    conceptoViejo = document.getString(Constants.BD_CONCEPTO);
                    etConcepto.setText(conceptoViejo);

                    montoViejo = document.getDouble(Constants.BD_MONTO);
                    String montoS = String.valueOf(montoViejo);
                    etMonto.setText(montoS);

                    boolean dolar = document.getBoolean(Constants.BD_DOLAR);
                    if (dolar) {
                        rbDolar.setChecked(true);
                    } else {
                        rbBs.setChecked(true);
                    }

                    double duracionFrecuenciaD = document.getDouble(Constants.BD_DURACION_FRECUENCIA);
                    duracionFrecuenciaViejo = (int) duracionFrecuenciaD;
                    spFrecuencia.setSelection(duracionFrecuenciaViejo - 1);

                    String tipoFrecuencia = document.getString(Constants.BD_TIPO_FRECUENCIA);
                    switch (tipoFrecuencia) {
                        case "Dias":
                            rbDias.setChecked(true);
                            break;
                        case "Semanas":
                            rbSemanas.setChecked(true);
                            break;
                        case "Meses":
                            rbMeses.setChecked(true);
                            break;
                    }

                    Date fechaInicial = document.getDate(Constants.BD_FECHA_INCIAL);
                    tvFechaInicial.setText(new SimpleDateFormat("EEE d MMM yyyy", Locale.getDefault()).format(fechaInicial));

                    Date fechaFinal = document.getDate(Constants.BD_FECHA_FINAL);
                    if (fechaFinal != null) {
                        Calendar calendar = Calendar.getInstance();
                        calendar.setTime(fechaFinal);
                        mesFinal = calendar.get(Calendar.MONTH);
                        tvFechaFinal.setText(new SimpleDateFormat("EEE d MMM yyyy", Locale.getDefault()).format(fechaFinal));
                    } else {
                        mesFinal = 11;
                    }

                    String tipoPresupuesto = document.getString(Constants.BD_TIPO_PRESUPUESTO);
                    setChipTipoPresupuesto(tipoPresupuesto);

                } else {
                    Log.d(TAG, "No such document");
                    Toast.makeText(getContext(), "Error al cargar. Intente nuevamente", Toast.LENGTH_SHORT).show();
                }
                progressBar.setVisibility(View.GONE);
                etConceptoLayout.setEnabled(true);
                etMontoLayout.setEnabled(true);
                btnEditar.setEnabled(true);
            } else {
                Log.d(TAG, "get failed with ", task.getException());
                Toast.makeText(getContext(), getContext().getString(R.string.error_cargar_data), Toast.LENGTH_SHORT).show();
                progressBar.setVisibility(View.GONE);
                requireActivity().finish();
            }
        });
    }

    private void cargarItemUnico() {
        cargando = true;
        progressBar.setVisibility(View.VISIBLE);
        etConceptoLayout.setEnabled(false);
        etMontoLayout.setEnabled(false);
        btnEditar.setEnabled(false);

        db.collection(Constants.BD_GASTOS).document(Auth.INSTANCE.uidCurrentUser())
                .collection(yearSelected + "-" + mesSelected).document(idDoc).get().addOnCompleteListener(task -> {
            if (!isAdded() || getView() == null) return;
            cargando = false;
            if (task.isSuccessful()) {
                DocumentSnapshot document = task.getResult();
                if (document.exists()) {
                    cargado = true;

                    conceptoViejo = document.getString(Constants.BD_CONCEPTO);
                    etConcepto.setText(conceptoViejo);

                    montoViejo = document.getDouble(Constants.BD_MONTO);
                    String montoS = String.valueOf(montoViejo);
                    etMonto.setText(montoS);

                    boolean dolar = document.getBoolean(Constants.BD_DOLAR);
                    if (dolar) {
                        rbDolar.setChecked(true);
                    } else {
                        rbBs.setChecked(true);
                    }

                    String tipoPresupuesto = document.getString(Constants.BD_TIPO_PRESUPUESTO);
                    setChipTipoPresupuesto(tipoPresupuesto);

                } else {
                    Log.d(TAG, "No such document");
                    Toast.makeText(getContext(), "Error al cargar. Intente nuevamente", Toast.LENGTH_SHORT).show();
                }
                progressBar.setVisibility(View.GONE);
                etConceptoLayout.setEnabled(true);
                etMontoLayout.setEnabled(true);
                btnEditar.setEnabled(true);
            } else {
                Log.d(TAG, "get failed with ", task.getException());
                Toast.makeText(getContext(), getContext().getString(R.string.error_cargar_data), Toast.LENGTH_SHORT).show();
                progressBar.setVisibility(View.GONE);
                requireActivity().finish();
            }
        });
    }


    private void validarDatos() {
        boolean conceptoValido;
        boolean montoValido;

        conceptoNuevo = etConcepto.getText().toString();
        String monto = etMonto.getText().toString();

        if (!conceptoNuevo.isEmpty()) {
            conceptoValido = true;
        } else {
            etConceptoLayout.setError("Campo obligatorio");
            conceptoValido = false;
        }

        if (!monto.isEmpty()) {
            montoNuevo = Double.parseDouble(monto);
            if (montoNuevo > 0) {
                montoValido = true;
            } else {
                etMontoLayout.setError("El monto debe ser mayor a cero");
                montoValido = false;
            }
        } else {
            etMontoLayout.setError("Campo obligatorio");
            montoValido = false;
        }

        if (montoValido && conceptoValido) {
            if (mesUnico) {
                actualizarItemUnico();
            } else {
                if (rbEditAllMonth.isChecked()) {
                    actualizarItemPeriodicoAllMonth();
                } else {
                    actualizarItemPeriodicoJustMonth();
                }
            }
        }

    }

    private void actualizarItemPeriodicoJustMonth() {
        if (!guardado.iniciar()) return;
        String mensajeExito = getString(R.string.process_succes);

        Map<String, Object> item = new HashMap<>();
        item.put(Constants.BD_DURACION_FRECUENCIA, duracionFrecuenciaViejo);

        if (!conceptoViejo.equals(conceptoNuevo)) {
            item.put(Constants.BD_CONCEPTO, conceptoNuevo);
        }
        if (montoNuevo != montoViejo) {
            item.put(Constants.BD_MONTO, montoNuevo);
        }
        item.put(Constants.BD_DOLAR, rbDolar.isChecked());
        if (rbDias.isChecked()) {
            item.put(Constants.BD_TIPO_FRECUENCIA, "Dias");
        }
        if (rbSemanas.isChecked()) {
            item.put(Constants.BD_TIPO_FRECUENCIA, "Semanas");
        }
        if (rbMeses.isChecked()) {
            item.put(Constants.BD_TIPO_FRECUENCIA, "Meses");
        }
        item.put(Constants.BD_TIPO_PRESUPUESTO, getTipoPresupuestoSeleccionado());

        db.collection(Constants.BD_GASTOS).document(Auth.INSTANCE.uidCurrentUser())
                .collection(yearSelected + "-" + mesSelected).document(idDoc)
                .update(item)
                .addOnSuccessListener(aVoid -> {
                    guardado.completar(mensajeExito);
                })
                .addOnFailureListener(e -> {
                    Log.w(TAG, "Error updating document: " + e.getClass().getSimpleName());
                    guardado.fallar("Error al modificar. Intente nuevamente");
                });
    }


    private void actualizarItemPeriodicoAllMonth() {
        if (!guardado.iniciar()) return;
        String mensajeExito = getString(R.string.process_succes);
        String mensajeError = getString(R.string.error_guardar_data);

        int duracionFrecuenciaNuevo = spFrecuencia.getSelectedItemPosition() + 1;
        Map<String, Object> item = new HashMap<>();

        if (!conceptoViejo.equals(conceptoNuevo)) {
            item.put(Constants.BD_CONCEPTO, conceptoNuevo);
        }
        if (montoNuevo != montoViejo) {
            item.put(Constants.BD_MONTO, montoNuevo);
        }
        if (rbBs.isChecked()) {
            item.put(Constants.BD_DOLAR, false);
        }
        if (rbDolar.isChecked()) {
            item.put(Constants.BD_DOLAR, true);
        }
        if (duracionFrecuenciaNuevo != duracionFrecuenciaViejo) {
            item.put(Constants.BD_DURACION_FRECUENCIA, duracionFrecuenciaNuevo);
        }
        if (rbDias.isChecked()) {
            item.put(Constants.BD_TIPO_FRECUENCIA, "Dias");
        }
        if (rbSemanas.isChecked()) {
            item.put(Constants.BD_TIPO_FRECUENCIA, "Semanas");
        }
        if (rbMeses.isChecked()) {
            item.put(Constants.BD_TIPO_FRECUENCIA, "Meses");
        }
        item.put(Constants.BD_TIPO_PRESUPUESTO, getTipoPresupuestoSeleccionado());

        for (int i = mesSelected; i < (mesFinal+1); i++) {
            final int finalI = i;
            db.collection(Constants.BD_GASTOS).document(Auth.INSTANCE.uidCurrentUser())
                    .collection(yearSelected + "-" + i).document(idDoc)
                    .update(item)
                    .addOnSuccessListener(aVoid -> {
                        Log.d(TAG, "DocumentSnapshot successfully updated!");
                        if (finalI == mesFinal) {
                            guardado.completar(mensajeExito);
                        }
                    })
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Error updating document: " + e.getClass().getSimpleName());
                        if (finalI > mesSelected) {
                            guardado.completar(mensajeExito);
                        } else {
                            guardado.fallar(mensajeError);
                        }
                    });
        }
    }

    private void actualizarItemUnico() {
        if (!guardado.iniciar()) return;
        String mensajeExito = getString(R.string.process_succes);

        Map<String, Object> item = new HashMap<>();

        if (!conceptoViejo.equals(conceptoNuevo)) {
            item.put(Constants.BD_CONCEPTO, conceptoNuevo);
        }
        if (montoNuevo != montoViejo) {
            item.put(Constants.BD_MONTO, montoNuevo);
        }
        if (rbBs.isChecked()) {
            item.put(Constants.BD_DOLAR, false);
        }
        if (rbDolar.isChecked()) {
            item.put(Constants.BD_DOLAR, true);
        }
        item.put(Constants.BD_TIPO_PRESUPUESTO, getTipoPresupuestoSeleccionado());

            db.collection(Constants.BD_GASTOS).document(Auth.INSTANCE.uidCurrentUser())
                    .collection(yearSelected + "-" + mesSelected).document(idDoc)
                    .update(item)
                    .addOnSuccessListener(aVoid -> {
                        Log.d(TAG, "DocumentSnapshot successfully updated!");
                        guardado.completar(mensajeExito);
                    })
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Error updating document: " + e.getClass().getSimpleName());
                        guardado.fallar("Error al modificar. Intente nuevamente");
                    });

    }

    private String getTipoPresupuestoSeleccionado() {
        int checkedId = chipGroupTipoPresupuesto.getCheckedChipId();
        if (checkedId == R.id.chip_ahorro_capitalizable) {
            return TipoPresupuesto.AHORRO_CAPITALIZABLE;
        } else if (checkedId == R.id.chip_pago_deuda) {
            return TipoPresupuesto.PAGO_DEUDA;
        }
        return TipoPresupuesto.GASTO_NORMAL;
    }

    private void setChipTipoPresupuesto(String tipoPresupuesto) {
        if (TipoPresupuesto.AHORRO_CAPITALIZABLE.equals(tipoPresupuesto)) {
            Chip chip = chipGroupTipoPresupuesto.findViewById(R.id.chip_ahorro_capitalizable);
            if (chip != null) chip.setChecked(true);
        } else if (TipoPresupuesto.PAGO_DEUDA.equals(tipoPresupuesto)) {
            Chip chip = chipGroupTipoPresupuesto.findViewById(R.id.chip_pago_deuda);
            if (chip != null) chip.setChecked(true);
        } else {
            Chip chip = chipGroupTipoPresupuesto.findViewById(R.id.chip_gasto_normal);
            if (chip != null) chip.setChecked(true);
        }
    }
}
