package com.multirestro.app.admin_panel.create_outlet

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.multirestro.app.R
import com.multirestro.app.admin_panel.AdminPanelHomeActivity
import com.multirestro.app.databinding.FragmentAdminCreateOutletBinding

class AdminCreateOutletFragment : Fragment() {

    private var _binding: FragmentAdminCreateOutletBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAdminCreateOutletBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i("AdminCreateOutletFragment", "Navigation: AdminCreateOutletFragment Opened")

        binding.newResToolbar.toolbarTvTitle.text = getString(R.string.create_new_res)
        binding.newResToolbar.toolbarImgMenu.visibility = View.GONE
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
