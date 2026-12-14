
package com.clipcraft.model;

public class User {

    private int userId;
    private String username;
    private String email;
    private String passwordHash;
    private String passwordSalt;
    private String createdAt;

    public User(int userId, String username, String email,
                String passwordHash, String passwordSalt,
                String createdAt) {

        this.userId = userId;
        this.username = username;
        this.email = email;
        this.passwordHash = passwordHash;
        this.passwordSalt = passwordSalt;
        this.createdAt = createdAt;
    }

    public int getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getPasswordSalt() {
        return passwordSalt;
    }

    public String getCreatedAt() {
        return createdAt;
    }
}

