
package com.clipcraft.test;

import com.clipcraft.dao.UserDAO;
import com.clipcraft.model.User;

import java.sql.SQLException;
import java.util.Optional;

public class DatabaseTest {

    public static void main(String[] args) {

        UserDAO userDAO = new UserDAO();

        try {

            String email = "test@clipcraft.com";

            // Avoid inserting the same test user twice
            if (userDAO.emailExists(email)) {
                System.out.println("Test user already exists.");
            } else {

                int userId = userDAO.createUser(
                        "TestUser",
                        email,
                        "TEST_HASH",
                        "TEST_SALT"
                );

                System.out.println(
                        "User inserted successfully! ID: " + userId
                );
            }

            // Retrieve user
            Optional<User> user =
                    userDAO.findByEmail(email);

            if (user.isPresent()) {

                System.out.println("User retrieved successfully!");

                System.out.println(
                        "Username: " + user.get().getUsername()
                );

                System.out.println(
                        "Email: " + user.get().getEmail()
                );

            } else {
                System.out.println("User not found.");
            }

        } catch (SQLException e) {

            System.out.println("Database test failed!");
            e.printStackTrace();
        }
    }
}

