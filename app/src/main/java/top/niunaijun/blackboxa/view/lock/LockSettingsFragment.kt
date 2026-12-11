package top.niunaijun.blackboxa.view.lock

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import top.niunaijun.blackboxa.R
import top.niunaijun.blackboxa.util.AppLockManager

/** Settings for the app lock, duress password and icon/lock screen disguise. */
class LockSettingsFragment : PreferenceFragmentCompat() {

    private lateinit var enabledSwitch: SwitchPreferenceCompat
    private lateinit var passwordPreference: Preference
    private lateinit var duressPreference: Preference
    private lateinit var disguisePreference: Preference

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val context = requireContext()
        val screen = preferenceManager.createPreferenceScreen(context)

        screen.addPreference(Preference(context).apply {
            isPersistent = false
            title = getString(R.string.lock_settings_note)
            isEnabled = false
        })

        val category = PreferenceCategory(context).apply {
            isPersistent = false
            title = getString(R.string.app_lock)
            screen.addPreference(this)
        }

        enabledSwitch = SwitchPreferenceCompat(context).apply {
            isPersistent = false
            key = "lock_enabled"
            title = getString(R.string.lock_enable)
            isChecked = AppLockManager.isEnabled(context)
            setOnPreferenceChangeListener { _, newValue ->
                val enable = newValue as? Boolean ?: return@setOnPreferenceChangeListener false
                if (enable && !AppLockManager.hasPassword(context)) {
                    promptNewPassword { AppLockManager.setEnabled(context, true); refresh() }
                    false
                } else {
                    AppLockManager.setEnabled(context, enable)
                    if (enable) AppLockManager.markUnlocked() else AppLockManager.lock()
                    isChecked = enable
                    refresh()
                    true
                }
            }
        }
        category.addPreference(enabledSwitch)

        passwordPreference = Preference(context).apply {
            isPersistent = false
            setOnPreferenceClickListener {
                if (AppLockManager.hasPassword(context)) {
                    changePassword()
                } else {
                    promptNewPassword { refresh() }
                }
                true
            }
        }
        category.addPreference(passwordPreference)

        duressPreference = Preference(context).apply {
            isPersistent = false
            setOnPreferenceClickListener {
                if (!AppLockManager.hasPassword(context)) {
                    toast(R.string.lock_password_required)
                } else {
                    promptDuress()
                }
                true
            }
        }
        category.addPreference(duressPreference)

        disguisePreference = Preference(context).apply {
            isPersistent = false
            setOnPreferenceClickListener {
                if (!AppLockManager.isEnabled(context)) {
                    toast(R.string.lock_password_required)
                } else {
                    promptDisguise()
                }
                true
            }
        }
        category.addPreference(disguisePreference)

        category.addPreference(Preference(context).apply {
            isPersistent = false
            title = getString(R.string.lock_now)
            setOnPreferenceClickListener {
                if (AppLockManager.isEnabled(context)) {
                    AppLockManager.lock()
                    startActivity(Intent(context, LockActivity::class.java))
                    try {
                        requireActivity().finishAffinity()
                    } catch (t: Throwable) {
                    }
                } else {
                    toast(R.string.lock_password_required)
                }
                true
            }
        })

        preferenceScreen = screen
        refresh()
    }

    private fun refresh() {
        val context = requireContext()
        if (::enabledSwitch.isInitialized) enabledSwitch.isChecked = AppLockManager.isEnabled(context)
        if (::passwordPreference.isInitialized) {
            passwordPreference.title = getString(
                    if (AppLockManager.hasPassword(context)) R.string.lock_change_password
                    else R.string.lock_set_password)
            passwordPreference.summary = if (AppLockManager.hasPassword(context)) {
                getString(R.string.lock_password_set)
            } else {
                ""
            }
        }
        if (::duressPreference.isInitialized) {
            duressPreference.summary = getString(
                    if (AppLockManager.hasDuress(context)) R.string.lock_duress_set
                    else R.string.lock_duress_unset)
        }
        if (::disguisePreference.isInitialized) {
            val disguise = when (AppLockManager.disguise(context)) {
                AppLockManager.DISGUISE_CALCULATOR -> getString(R.string.lock_disguise_calculator)
                AppLockManager.DISGUISE_CALENDAR -> getString(R.string.lock_disguise_calendar)
                else -> getString(R.string.lock_disguise_none)
            }
            disguisePreference.summary = disguise
        }
    }

    private fun promptNewPassword(onDone: () -> Unit) {
        val layout = passwordLayout(confirm = true)
        val newInput = layout.getChildAt(0) as EditText
        val confirmInput = layout.getChildAt(1) as EditText
        val dialog = AlertDialog.Builder(requireContext())
                .setTitle(R.string.lock_set_password)
                .setView(layout)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val password = newInput.text.toString()
                if (password.isEmpty()) {
                    toast(R.string.lock_password_empty)
                    return@setOnClickListener
                }
                if (password != confirmInput.text.toString()) {
                    toast(R.string.lock_password_mismatch)
                    return@setOnClickListener
                }
                AppLockManager.setPassword(requireContext(), password)
                AppLockManager.setNumericPassword(requireContext(), password.all { it.isDigit() })
                dialog.dismiss()
                onDone()
                refresh()
            }
        }
        dialog.show()
    }

    private fun changePassword() {
        val context = requireContext()
        val layout = passwordLayout(confirm = true, withOld = true)
        val oldInput = layout.getChildAt(0) as EditText
        val newInput = layout.getChildAt(1) as EditText
        val confirmInput = layout.getChildAt(2) as EditText
        val dialog = AlertDialog.Builder(context)
                .setTitle(R.string.lock_change_password)
                .setView(layout)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val old = oldInput.text.toString()
                val password = newInput.text.toString()
                if (!AppLockManager.verify(context, old)) {
                    toast(R.string.lock_wrong_old_password)
                    return@setOnClickListener
                }
                if (password.isEmpty()) {
                    toast(R.string.lock_password_empty)
                    return@setOnClickListener
                }
                if (password != confirmInput.text.toString()) {
                    toast(R.string.lock_password_mismatch)
                    return@setOnClickListener
                }
                val numeric = password.all { it.isDigit() }
                if (!numeric && AppLockManager.disguise(context)
                        == AppLockManager.DISGUISE_CALCULATOR) {
                    AppLockManager.setDisguise(context, AppLockManager.DISGUISE_NONE)
                }
                AppLockManager.setPassword(context, password)
                AppLockManager.setNumericPassword(context, numeric)
                dialog.dismiss()
                refresh()
            }
        }
        dialog.show()
    }

    private fun promptDuress() {
        val context = requireContext()
        AlertDialog.Builder(context)
                .setTitle(R.string.lock_duress)
                .setMessage(R.string.lock_duress_warning)
                .setNeutralButton(R.string.lock_duress_remove) { _, _ ->
                    AppLockManager.setDuress(context, null)
                    AppLockManager.setNumericDuress(context, false)
                    refresh()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.lock_set_password) { _, _ ->
                    val layout = passwordLayout(confirm = true)
                    val first = layout.getChildAt(0) as EditText
                    val second = layout.getChildAt(1) as EditText
                    val dialog = AlertDialog.Builder(context)
                            .setTitle(R.string.lock_duress)
                            .setView(layout)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(android.R.string.ok, null)
                            .create()
                    dialog.setOnShowListener {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                            val password = first.text.toString()
                            if (password.isEmpty()) {
                                toast(R.string.lock_password_empty)
                                return@setOnClickListener
                            }
                            if (password != second.text.toString()) {
                                toast(R.string.lock_password_mismatch)
                                return@setOnClickListener
                            }
                            if (AppLockManager.disguise(context)
                                    == AppLockManager.DISGUISE_CALCULATOR
                                    && !password.all { it.isDigit() }) {
                                toast(R.string.lock_disguise_numeric_required)
                                return@setOnClickListener
                            }
                            AppLockManager.setDuress(context, password)
                            AppLockManager.setNumericDuress(context,
                                    password.all { it.isDigit() })
                            dialog.dismiss()
                            refresh()
                        }
                    }
                    dialog.show()
                }
                .show()
    }

    private fun promptDisguise() {
        val context = requireContext()
        val labels = arrayOf(
                getString(R.string.lock_disguise_none),
                getString(R.string.lock_disguise_calculator),
                getString(R.string.lock_disguise_calendar)
        )
        AlertDialog.Builder(context)
                .setTitle(R.string.lock_disguise)
                .setSingleChoiceItems(labels, AppLockManager.disguise(context)) { dialog, which ->
                    if (which == AppLockManager.DISGUISE_CALCULATOR
                            && (!AppLockManager.isNumericPassword(context)
                            || (AppLockManager.hasDuress(context)
                            && !AppLockManager.isNumericDuress(context)))) {
                        toast(R.string.lock_disguise_numeric_required)
                    } else {
                        AppLockManager.setDisguise(context, which)
                        refresh()
                    }
                    dialog.dismiss()
                }
                .show()
    }

    private fun passwordLayout(confirm: Boolean, withOld: Boolean = false): LinearLayout {
        val context = requireContext()
        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
        }
        if (withOld) {
            layout.addView(passwordField(R.string.lock_old_password))
        }
        layout.addView(passwordField(R.string.lock_new_password))
        if (confirm) {
            layout.addView(passwordField(R.string.lock_confirm_password))
        }
        return layout
    }

    private fun passwordField(hintRes: Int): EditText {
        return EditText(requireContext()).apply {
            hint = getString(hintRes)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    private fun toast(resId: Int) {
        Toast.makeText(requireContext(), resId, Toast.LENGTH_SHORT).show()
    }
}
