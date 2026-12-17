package com.example.myapplication

import android.content.Intent
import android.os.Bundle
import android.util.Patterns
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.myapplication.databinding.ActivityAuthBinding
import com.google.firebase.auth.FirebaseAuth

class AuthActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAuthBinding
    private val auth: FirebaseAuth by lazy { FirebaseAuth.getInstance() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (auth.currentUser != null) {
            openMainAndFinish()
            return
        }

        enableEdgeToEdge()
        binding = ActivityAuthBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.authRoot) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        binding.signInButton.setOnClickListener {
            authenticate(isRegistration = false)
        }

        binding.registerButton.setOnClickListener {
            authenticate(isRegistration = true)
        }
    }

    private fun authenticate(isRegistration: Boolean) {
        val email = binding.emailEditText.text?.toString()?.trim().orEmpty()
        val password = binding.passwordEditText.text?.toString().orEmpty()

        binding.emailInputLayout.error = null
        binding.passwordInputLayout.error = null
        binding.errorTextView.visibility = View.GONE

        var isValid = true
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.emailInputLayout.error = getString(R.string.error_email_required)
            isValid = false
        }
        if (password.length < MIN_PASSWORD_LENGTH) {
            binding.passwordInputLayout.error = getString(R.string.error_password_short)
            isValid = false
        }
        if (!isValid) return

        setLoading(true)

        val task = if (isRegistration) {
            auth.createUserWithEmailAndPassword(email, password)
        } else {
            auth.signInWithEmailAndPassword(email, password)
        }

        task.addOnCompleteListener(this) { result ->
            setLoading(false)
            if (result.isSuccessful) {
                openMainAndFinish()
            } else {
                val message = result.exception?.localizedMessage
                binding.errorTextView.text = if (message.isNullOrBlank()) {
                    getString(R.string.error_auth_unknown)
                } else {
                    getString(R.string.error_auth_failed, message)
                }
                binding.errorTextView.visibility = View.VISIBLE
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.authProgress.visibility = if (loading) View.VISIBLE else View.GONE
        binding.signInButton.isEnabled = !loading
        binding.registerButton.isEnabled = !loading
        binding.emailEditText.isEnabled = !loading
        binding.passwordEditText.isEnabled = !loading
    }

    private fun openMainAndFinish() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    companion object {
        private const val MIN_PASSWORD_LENGTH = 6
    }
}
