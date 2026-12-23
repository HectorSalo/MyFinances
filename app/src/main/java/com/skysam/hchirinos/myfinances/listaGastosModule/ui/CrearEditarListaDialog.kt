package com.skysam.hchirinos.myfinances.listaGastosModule.ui

import android.app.Dialog
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.ViewModelProvider
import com.bumptech.glide.Glide
import com.skysam.hchirinos.myfinances.R
import com.skysam.hchirinos.myfinances.common.utils.ClassesCommon
import com.skysam.hchirinos.myfinances.common.utils.GuardadoViewModel
import com.skysam.hchirinos.myfinances.databinding.DialogCrearListaBinding

class CrearEditarListaDialog : DialogFragment(), CrearEditarListaClick {
    private var _binding : DialogCrearListaBinding? = null
    private val binding get() = _binding!!
    private var dialog : AlertDialog? = null
    private lateinit var viewModel: CrearEditarListaViewModel

    private val twoPane get() = requireArguments().getBoolean(ARG_TWO_PANE)
    private val idLista get() = requireArguments().getString(ARG_ID_LISTA)


    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) showImage(uri)
    }


    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogCrearListaBinding.inflate(layoutInflater)

        viewModel = ViewModelProvider(this)[CrearEditarListaViewModel::class.java]
        val imagenOriginal = requireArguments().getString(ARG_IMAGEN)
        viewModel.iniciar(
                idLista,
                imagenOriginal,
                if (savedInstanceState != null) savedInstanceState.getString(KEY_IMAGEN) else imagenOriginal,
                savedInstanceState?.getString(KEY_URI_LOCAL),
                savedInstanceState != null
        )

        var title = getString(R.string.btn_nueva_lista)
        if (idLista != null) {
            binding.etNombre.setText(requireArguments().getString(ARG_NOMBRE))
            title = getString(R.string.text_editar_lista)
        }

        val builder = AlertDialog.Builder(requireContext())
                .setTitle(title)
                .setView(binding.root)
                .setPositiveButton(getString(R.string.btn_guardar), null)
                .setNegativeButton(getString(R.string.btn_cancelar), null)

        dialog = builder.create()
        dialog?.show()
        dialog?.getButton(DialogInterface.BUTTON_POSITIVE)?.setOnClickListener {
            binding.inputNombre.error = null
            validarLista()
        }

        binding.rgImagenes.setOnCheckedChangeListener { _, i ->
            when(i) {
                R.id.rb_imagenes_predifinidas -> {
                    binding.rvImagenesListas.visibility = View.VISIBLE
                    binding.ibGaleria.visibility = View.GONE
                }
                R.id.rb_galeria -> {
                    binding.rvImagenesListas.visibility = View.GONE
                    binding.ibGaleria.visibility = View.VISIBLE
                }
            }
        }

        binding.ibGaleria.setOnClickListener {
            pickImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        val uriLocal = viewModel.uriLocal
        if (uriLocal != null && !mostrarVistaPrevia(Uri.parse(uriLocal))) viewModel.uriLocal = null

        observar()

        return dialog as AlertDialog
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::viewModel.isInitialized) {
            outState.putString(KEY_IMAGEN, viewModel.imagen)
            outState.putString(KEY_URI_LOCAL, viewModel.uriLocal)
        }
    }

    private fun observar() {
        viewModel.imagenes.observe(this) { imagenes ->
            binding.rvImagenesListas.adapter = ImagenesListasAdapter(imagenes, requireContext(), this)

            val original = viewModel.imagenVieja
            if (viewModel.uriLocal == null && original != null && imagenes.none { it.photoUrl == original }) {
                Glide.with(this).load(original)
                        .error(R.drawable.ic_add_photo_96)
                        .into(binding.ibGaleria)
                if (viewModel.consumirGaleriaPendiente()) binding.rbGaleria.isChecked = true
            }
        }

        viewModel.progreso.observe(this) { binding.pbSubirImagen.progress = it }

        viewModel.estado.observe(this) { estado ->
            when (estado.tipo) {
                GuardadoViewModel.Tipo.GUARDANDO -> mostrarSubida(viewModel.subiendo)
                GuardadoViewModel.Tipo.INACTIVO -> mostrarSubida(false)
                GuardadoViewModel.Tipo.ERROR -> {
                    mostrarSubida(false)
                    Toast.makeText(context, estado.mensaje, Toast.LENGTH_SHORT).show()
                    viewModel.errorMostrado()
                    if (viewModel.cerrarTrasError) dismiss()
                }
                GuardadoViewModel.Tipo.COMPLETADO -> finalizar()
            }
        }
    }

    private fun mostrarSubida(subiendo: Boolean) {
        val visibility = if (subiendo) View.VISIBLE else View.GONE
        binding.tvSubirImagen.visibility = visibility
        binding.pbSubirImagen.visibility = visibility
        binding.etNombre.isEnabled = !subiendo
        binding.ibGaleria.isClickable = !subiendo
        isCancelable = !subiendo
    }

    private fun validarLista() {
        val nombre = binding.etNombre.text.toString()
        if (nombre.isEmpty()) {
            binding.inputNombre.error = getString(R.string.error_campo_vacio)
            return
        }

        if (binding.rbGaleria.isChecked) {
            if (viewModel.uriLocal == null) {
                Toast.makeText(context, getString(R.string.error_sin_imagen_galeria), Toast.LENGTH_SHORT).show()
            } else {
                viewModel.guardar(nombre, true)
            }
        } else {
            viewModel.guardar(nombre, false)
        }
    }

    private fun finalizar() {
        val activity = requireActivity()
        val nombre = viewModel.nombre

        if (idLista == null) {
            val docId = viewModel.idCreado
            if (twoPane) {
                val fragment = ListaPendientesDetailFragment().apply {
                    arguments = Bundle().apply {
                        putString(ListaPendientesDetailFragment.ARG_ITEM_ID, docId)
                        putString(ListaPendientesDetailFragment.ARG_ITEM_NOMBRE, nombre)
                    }
                }
                activity.supportFragmentManager
                        .beginTransaction()
                        .replace(R.id.listapendientes_detail_container, fragment)
                        .commit()
            } else {
                val intent = Intent(context, ListaPendientesDetailActivity::class.java).apply {
                    putExtra(ListaPendientesDetailFragment.ARG_ITEM_ID, docId)
                    putExtra(ListaPendientesDetailFragment.ARG_ITEM_NOMBRE, nombre)
                    putExtra(ListaPendientesDetailFragment.ARG_ITEM_IMAGEN, viewModel.imagen)
                }
                startActivity(intent)
            }
        } else {
            Toast.makeText(context, getString(R.string.process_succes), Toast.LENGTH_SHORT).show()
        }

        activity.supportFragmentManager.setFragmentResult(RESULTADO_GUARDADA, Bundle())
        dismiss()
    }

    override fun onImageClick(position: Int) {
        viewModel.imagen = viewModel.imagenes.value!![position].photoUrl
    }

    private fun showImage(uri: Uri) {
        if (mostrarVistaPrevia(uri)) viewModel.uriLocal = uri.toString()
    }

    private fun mostrarVistaPrevia(uri: Uri): Boolean {
        val sizeImagePreview = resources.getDimensionPixelSize(R.dimen.size_img_preview)
        val bitmap = ClassesCommon.reduceBitmap(uri.toString(), sizeImagePreview, sizeImagePreview)

        if (bitmap == null) {
            Toast.makeText(context, getString(R.string.error_image_notfound), Toast.LENGTH_SHORT).show()
            return false
        }

        binding.ibGaleria.setImageBitmap(bitmap)
        return true
    }

    companion object {
        const val RESULTADO_GUARDADA = "lista_guardada"
        private const val ARG_TWO_PANE = "two_pane"
        private const val ARG_ID_LISTA = "id_lista"
        private const val ARG_NOMBRE = "nombre"
        private const val ARG_IMAGEN = "imagen"
        private const val KEY_IMAGEN = "imagen_seleccionada"
        private const val KEY_URI_LOCAL = "uri_local"

        fun newInstance(twoPane: Boolean, idLista: String?, nombre: String?, imagen: String?) =
                CrearEditarListaDialog().apply {
                    arguments = Bundle().apply {
                        putBoolean(ARG_TWO_PANE, twoPane)
                        putString(ARG_ID_LISTA, idLista)
                        putString(ARG_NOMBRE, nombre)
                        putString(ARG_IMAGEN, imagen)
                    }
                }
    }
}
