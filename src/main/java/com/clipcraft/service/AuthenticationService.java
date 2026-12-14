
package com.clipcraft.service;

import com.clipcraft.dao.AppSettingsDAO;
import com.clipcraft.dao.UserDAO;
import com.clipcraft.model.User;
import com.clipcraft.util.PasswordUtil;

import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.util.Optional;

/**
 * Business logic for user registration, email/username login, password resets,
 * input validation, and persisting the remembered login identifier.
 */
public class AuthenticationService {

    private static final String KEY_REMEMBERED_LOGIN = "remembered_login";
    private static final String STRICT_EMAIL_REGEX =
            "^[A-Za-z0-9](?:[A-Za-z0-9._%+-]{0,62}[A-Za-z0-9])?@" +
            "(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\\.)+[A-Za-z]{2,24}$";

    private final UserDAO userDAO = new UserDAO();
    private final AppSettingsDAO settingsDAO = new AppSettingsDAO();

    public boolean isValidEmailFormat(String rawEmail) {
        if (rawEmail == null) return false;
        String email = rawEmail.trim();
        if (email.isEmpty() || email.length() > 254 || email.contains("..")) {
            return false;
        }
        return email.matches(STRICT_EMAIL_REGEX);
    }

    public boolean isEmailRegisteredLocally(String rawEmail) throws SQLException {
        if (rawEmail == null || rawEmail.isBlank()) return false;
        return userDAO.emailExists(rawEmail.trim().toLowerCase());
    }

    // Register a new account
    public int register(String username, String email,
                        char[] password)
            throws SQLException, GeneralSecurityException {

        username = username == null ? "" : username.trim();
        email = email == null ? "" : email.trim().toLowerCase();

        if (username.length() < 3) {
            throw new IllegalArgumentException(
                    "Username must contain at least 3 characters."
            );
        }

        if (username.contains(" ")) {
            throw new IllegalArgumentException(
                    "Username cannot contain spaces."
            );
        }

        if (!isValidEmailFormat(email)) {
            throw new IllegalArgumentException(
                    "Please enter a valid email address (e.g. name@example.com)."
            );
        }

        if (password == null || password.length < 8) {
            throw new IllegalArgumentException(
                    "Password must contain at least 8 characters."
            );
        }

        if (userDAO.usernameExists(username)) {
            throw new IllegalArgumentException(
                    "This username is already taken."
            );
        }

        if (userDAO.emailExists(email)) {
            throw new IllegalArgumentException(
                    "This email is already registered."
            );
        }

        String salt = PasswordUtil.generateSalt();

        String passwordHash =
                PasswordUtil.hashPassword(password, salt);

        return userDAO.createUser(
                username,
                email,
                passwordHash,
                salt
        );
    }

    // Login an existing user using either email or username
    public Optional<User> login(String identifier, char[] password)
            throws SQLException, GeneralSecurityException {

        String trimmed = identifier.trim();

        Optional<User> user =
                userDAO.findByEmailOrUsername(trimmed);

        if (user.isEmpty()) {
            return Optional.empty();
        }

        User existingUser = user.get();

        boolean valid = PasswordUtil.verifyPassword(
                password,
                existingUser.getPasswordHash(),
                existingUser.getPasswordSalt()
        );

        if (valid) {
            return Optional.of(existingUser);
        }

        return Optional.empty();
    }

    // Reset password after verifying email + username match an existing account
    public void resetPassword(String email, String username, char[] newPassword)
            throws SQLException, GeneralSecurityException {

        String normalizedEmail = email == null ? "" : email.trim().toLowerCase();
        String normalizedUsername = username == null ? "" : username.trim();

        if (normalizedEmail.isEmpty() || normalizedUsername.isEmpty()) {
            throw new IllegalArgumentException("Please enter both your registered email and username.");
        }

        if (newPassword == null || newPassword.length < 8) {
            throw new IllegalArgumentException("New password must contain at least 8 characters.");
        }

        Optional<User> existing = userDAO.findByEmail(normalizedEmail);
        if (existing.isEmpty()
                || !existing.get().getUsername().equalsIgnoreCase(normalizedUsername)) {
            throw new IllegalArgumentException("No account matched that email and username.");
        }

        String newSalt = PasswordUtil.generateSalt();
        String newHash = PasswordUtil.hashPassword(newPassword, newSalt);
        userDAO.updatePassword(existing.get().getUserId(), newHash, newSalt);
    }

    public void saveRememberedLogin(String identifier) {
        try {
            if (identifier == null || identifier.isBlank()) {
                settingsDAO.deleteGlobalSetting(KEY_REMEMBERED_LOGIN);
            } else {
                settingsDAO.saveGlobalSetting(KEY_REMEMBERED_LOGIN, identifier.trim());
            }
        } catch (SQLException ignored) {
        }
    }

    public String getRememberedLogin() {
        try {
            return settingsDAO.getGlobalSetting(KEY_REMEMBERED_LOGIN).orElse("");
        } catch (SQLException e) {
            return "";
        }
    }

    public void clearRememberedLogin() {
        try {
            settingsDAO.deleteGlobalSetting(KEY_REMEMBERED_LOGIN);
        } catch (SQLException ignored) {
        }
    }
}

