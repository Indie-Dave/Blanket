package com.dnslock.family

import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

/** The "Permanent" block list tab on the main screen (see [PermanentBlockManager]). */
class PermanentBlocksController(private val activity: AppCompatActivity) {

    private class AppChoice(val packageName: String, val label: String) {
        override fun toString() = label
    }

    private val statusText: TextView = activity.findViewById(R.id.permanentStatusText)
    private val siteInput: EditText = activity.findViewById(R.id.permanentSiteInput)
    private val appsEmptyText: TextView = activity.findViewById(R.id.permanentAppsEmptyText)
    private val appsContainer: LinearLayout = activity.findViewById(R.id.permanentAppsListContainer)
    private val sitesEmptyText: TextView = activity.findViewById(R.id.permanentSitesEmptyText)
    private val sitesContainer: LinearLayout = activity.findViewById(R.id.permanentSitesListContainer)

    init {
        activity.findViewById<Button>(R.id.addPermanentAppButton).setOnClickListener { pickApp() }
        activity.findViewById<Button>(R.id.addPermanentSiteButton).setOnClickListener { addSite() }
    }

    fun refresh() {
        val locked = PermanentBlockManager.isLocked(activity)
        statusText.setText(
            if (locked) R.string.permanent_status_locked else R.string.permanent_status_unlocked
        )

        val apps = PermanentBlockManager.getApps(activity)
            .map { AppChoice(it, BlockedAppsManager.getAppDisplayName(activity, it)) }
            .sortedBy { it.label.lowercase() }
        appsEmptyText.visibility = if (apps.isEmpty()) View.VISIBLE else View.GONE
        appsContainer.removeAllViews()
        for (app in apps) {
            appsContainer.addView(createRow(app.label, locked) {
                remove { PermanentBlockManager.removeApp(activity, app.packageName) }
            })
        }

        val sites = PermanentBlockManager.getSites(activity).sorted()
        sitesEmptyText.visibility = if (sites.isEmpty()) View.VISIBLE else View.GONE
        sitesContainer.removeAllViews()
        for (site in sites) {
            sitesContainer.addView(createRow(site, locked) {
                remove { PermanentBlockManager.removeSite(activity, site) }
            })
        }
    }

    private fun pickApp() {
        thread {
            val blocked = PermanentBlockManager.getApps(activity)
            val choices = InstalledAppsCache.getApps(activity)
                .filter {
                    it.packageName !in blocked &&
                        PermanentBlockManager.canBlockApp(activity, it.packageName)
                }
                .map { AppChoice(it.packageName, it.label) }
            activity.runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed) showAppPicker(choices)
            }
        }
    }

    private fun showAppPicker(choices: List<AppChoice>) {
        val adapter = ArrayAdapter(activity, android.R.layout.simple_list_item_1, choices)
        val search = EditText(activity).apply {
            setHint(R.string.app_timers_search_hint)
            inputType = InputType.TYPE_CLASS_TEXT
            maxLines = 1
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) =
                    adapter.filter.filter(s)
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        val list = ListView(activity).apply { this.adapter = adapter }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(search)
            addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.permanent_add_app)
            .setView(content)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        list.setOnItemClickListener { _, _, position, _ ->
            val app = adapter.getItem(position) ?: return@setOnItemClickListener
            dialog.dismiss()
            confirmAdd(app.label) {
                showAddResult(app.label, PermanentBlockManager.addApp(activity, app.packageName))
            }
        }
        dialog.show()
    }

    private fun addSite() {
        val input = siteInput.text.toString()
        if (input.isBlank()) return
        val domain = PermanentBlockManager.normalizeSite(input)
        if (domain == null) {
            toast(activity.getString(R.string.permanent_site_invalid))
            return
        }
        confirmAdd(domain) {
            siteInput.text.clear()
            showAddResult(domain, PermanentBlockManager.addSite(activity, domain))
        }
    }

    /** With the hard lock on, adding can't be undone, so ask first. */
    private fun confirmAdd(name: String, add: () -> Unit) {
        if (!PermanentBlockManager.isLocked(activity)) {
            add()
            return
        }
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.permanent_confirm_title, name))
            .setMessage(R.string.permanent_confirm_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.permanent_confirm_button) { _, _ -> add() }
            .show()
    }

    private fun showAddResult(name: String, added: Boolean) {
        refresh()
        toast(
            activity.getString(
                if (added) R.string.blocked_site_added else R.string.blocked_site_duplicate, name
            )
        )
    }

    private fun remove(doRemove: () -> Boolean) {
        val run = {
            if (!doRemove()) toast(activity.getString(R.string.permanent_status_locked))
            refresh()
        }
        if (PasswordManager.isPasswordSet(activity)) {
            PasswordDialog.showVerify(
                activity, activity.getString(R.string.enter_password_title), onSuccess = run
            )
        } else {
            run()
        }
    }

    private fun createRow(name: String, locked: Boolean, onRemove: () -> Unit): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        row.addView(TextView(activity).apply {
            text = if (locked) "🔒  $name" else name
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        if (!locked) {
            row.addView(Button(activity).apply {
                setText(R.string.remove_blocked_app)
                setOnClickListener { onRemove() }
            })
        }
        return row
    }

    private fun toast(message: String) =
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()

    private fun dp(value: Int): Int = (value * activity.resources.displayMetrics.density).toInt()
}
