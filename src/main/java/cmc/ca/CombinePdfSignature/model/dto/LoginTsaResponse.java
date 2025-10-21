package cmc.ca.CombinePdfSignature.model.dto;

import lombok.Data;

@Data
public class LoginTsaResponse {
    private String token;
    private User user;

    public static class User {
        private String id;
        private String username;
        private String role;

        // getters, setters
        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public String getRole() { return role; }
        public void setRole(String role) { this.role = role; }
    }
}
