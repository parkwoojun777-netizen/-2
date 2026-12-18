package com.multigame.launcher.profile

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.multigame.launcher.R

/** Android 10+: the system asks which kind of provisioning we want. Always a work profile. */
class ProvisioningModeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_OK, Intent().putExtra("android.app.extra.PROVISIONING_MODE", 2 /* MANAGED_PROFILE */))
        finish()
    }
}

/** Android 12+: launched in the new profile right after it is created. */
class PolicyComplianceActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProfileSetup.finishSetup(this, ProfileSetup.packagesFrom(intent))
        setResult(RESULT_OK)
        finish()
    }
}

/** Android 8-11: launched in the new profile when provisioning succeeds. */
class ProvisioningSuccessActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ProfileSetup.finishSetup(this, ProfileSetup.packagesFrom(intent))
        Toast.makeText(this, R.string.profile_ready, Toast.LENGTH_LONG).show()
        finish()
    }
}

