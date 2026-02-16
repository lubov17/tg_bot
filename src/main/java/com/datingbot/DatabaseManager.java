package com.datingbot;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public class DatabaseManager {
    private static final Logger logger = LoggerFactory.getLogger(DatabaseManager.class);
    private HikariDataSource dataSource;

    public DatabaseManager() {
        initializeDataSource();
    }

    private void initializeDataSource() {
        try {
            Properties config = loadConfig();

            String host = config.getProperty("db.host", "127.0.0.1");
            String port = config.getProperty("db.port", "3306");
            String dbName = config.getProperty("db.name", "dating_bot");
            String user = config.getProperty("db.user", "root");
            String password = config.getProperty("db.password", "");

            logger.info("Initializing database connection to: {}@{}:{}/{}", user, host, port, dbName);

            Properties props = new Properties();
            props.setProperty("dataSourceClassName", "com.mysql.cj.jdbc.MysqlDataSource");
            props.setProperty("dataSource.serverName", host);
            props.setProperty("dataSource.port", port);
            props.setProperty("dataSource.databaseName", dbName);
            props.setProperty("dataSource.user", user);
            props.setProperty("dataSource.password", password);

            props.setProperty("dataSource.cachePrepStmts", "true");
            props.setProperty("dataSource.prepStmtCacheSize", "250");
            props.setProperty("dataSource.prepStmtCacheSqlLimit", "2048");
            props.setProperty("dataSource.useSSL", "false");
            props.setProperty("dataSource.allowPublicKeyRetrieval", "true");
            props.setProperty("dataSource.characterEncoding", "UTF-8");

            HikariConfig hikariConfig = new HikariConfig(props);
            hikariConfig.setMaximumPoolSize(10);
            hikariConfig.setMinimumIdle(2);
            hikariConfig.setConnectionTimeout(30000);
            hikariConfig.setIdleTimeout(600000);
            hikariConfig.setMaxLifetime(1800000);
            hikariConfig.setPoolName("DatingBotPool");
            hikariConfig.setConnectionTestQuery("SELECT 1");

            dataSource = new HikariDataSource(hikariConfig);

            try (Connection testConn = dataSource.getConnection()) {
                logger.info("✅ Database connection pool initialized successfully!");
            }

        } catch (Exception e) {
            logger.error("❌ Error initializing database connection", e);
            throw new RuntimeException("Failed to initialize database", e);
        }
    }

    private Properties loadConfig() {
        Properties config = new Properties();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream("bot.properties")) {
            if (input == null) {
                logger.warn("Configuration file 'bot.properties' not found. Using default values.");
                config.setProperty("db.host", "127.0.0.1");
                config.setProperty("db.port", "3306");
                config.setProperty("db.name", "dating_bot");
                config.setProperty("db.user", "root");
                config.setProperty("db.password", "");
            } else {
                config.load(input);
                logger.info("Configuration loaded from bot.properties");
            }
        } catch (Exception e) {
            logger.error("Error loading configuration", e);
            config.setProperty("db.host", "127.0.0.1");
            config.setProperty("db.port", "3306");
            config.setProperty("db.name", "dating_bot");
            config.setProperty("db.user", "root");
            config.setProperty("db.password", "");
        }
        return config;
    }

    public void initializeDatabase() {
        String[] createTables = {
                """
            CREATE TABLE IF NOT EXISTS users (
                user_id BIGINT PRIMARY KEY,
                chat_id BIGINT NOT NULL,
                username VARCHAR(255),
                first_name VARCHAR(255) NOT NULL,
                last_name VARCHAR(255),
                age INT,
                gender ENUM('MALE', 'FEMALE', 'OTHER') DEFAULT 'OTHER',
                city VARCHAR(255),
                bio TEXT,
                looking_for_gender ENUM('MALE', 'FEMALE', 'ANY') DEFAULT 'ANY',
                looking_for_age_min INT DEFAULT 18,
                looking_for_age_max INT DEFAULT 100,
                registration_date TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                last_active TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                is_active BOOLEAN DEFAULT TRUE,
                INDEX idx_age (age),
                INDEX idx_gender (gender),
                INDEX idx_active (is_active)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """,

                """
            CREATE TABLE IF NOT EXISTS likes (
                like_id INT AUTO_INCREMENT PRIMARY KEY,
                from_user_id BIGINT NOT NULL,
                to_user_id BIGINT NOT NULL,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                FOREIGN KEY (from_user_id) REFERENCES users(user_id) ON DELETE CASCADE,
                FOREIGN KEY (to_user_id) REFERENCES users(user_id) ON DELETE CASCADE,
                UNIQUE KEY unique_like (from_user_id, to_user_id),
                INDEX idx_from_user (from_user_id),
                INDEX idx_to_user (to_user_id)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """,

                """
            CREATE TABLE IF NOT EXISTS matches (
                match_id INT AUTO_INCREMENT PRIMARY KEY,
                user1_id BIGINT NOT NULL,
                user2_id BIGINT NOT NULL,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                is_active BOOLEAN DEFAULT TRUE,
                FOREIGN KEY (user1_id) REFERENCES users(user_id) ON DELETE CASCADE,
                FOREIGN KEY (user2_id) REFERENCES users(user_id) ON DELETE CASCADE,
                UNIQUE KEY unique_match (user1_id, user2_id),
                INDEX idx_user1 (user1_id),
                INDEX idx_user2 (user2_id)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
            """
        };

        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement()) {

            for (String sql : createTables) {
                try {
                    stmt.execute(sql);
                } catch (SQLException e) {
                    logger.error("Error creating table", e);
                }
            }

            logger.info("Database tables initialized successfully");

        } catch (SQLException e) {
            logger.error("Error initializing database tables", e);
        }
    }

    public UserProfile getUserProfile(Long userId) {
        String sql = "SELECT * FROM users WHERE user_id = ?";

        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setLong(1, userId);
            ResultSet rs = pstmt.executeQuery();

            if (rs.next()) {
                return extractUserProfile(rs);
            }

        } catch (SQLException e) {
            logger.error("Error getting user profile for user {}", userId, e);
        }

        return null;
    }

    public void saveOrUpdateUser(UserProfile user) {
        String sql = """
            INSERT INTO users (user_id, chat_id, username, first_name, last_name, age, gender, city, bio, 
                              looking_for_gender, looking_for_age_min, looking_for_age_max, last_active)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
            ON DUPLICATE KEY UPDATE
                username = VALUES(username),
                first_name = VALUES(first_name),
                last_name = VALUES(last_name),
                age = VALUES(age),
                gender = VALUES(gender),
                city = VALUES(city),
                bio = VALUES(bio),
                looking_for_gender = VALUES(looking_for_gender),
                looking_for_age_min = VALUES(looking_for_age_min),
                looking_for_age_max = VALUES(looking_for_age_max),
                last_active = VALUES(last_active)
            """;

        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setLong(1, user.getUserId());
            pstmt.setLong(2, user.getChatId());
            pstmt.setString(3, user.getUsername());
            pstmt.setString(4, user.getFirstName());
            pstmt.setString(5, user.getLastName());
            pstmt.setObject(6, user.getAge());
            pstmt.setString(7, user.getGender() != null ? user.getGender().name() : "OTHER");
            pstmt.setString(8, user.getCity());
            pstmt.setString(9, user.getBio());
            pstmt.setString(10, user.getLookingForGender() != null ? user.getLookingForGender().name() : "ANY");
            pstmt.setObject(11, user.getLookingForAgeMin() != null ? user.getLookingForAgeMin() : 18);
            pstmt.setObject(12, user.getLookingForAgeMax() != null ? user.getLookingForAgeMax() : 100);

            pstmt.executeUpdate();

        } catch (SQLException e) {
            logger.error("Error saving user profile for user {}", user.getUserId(), e);
        }
    }

    public List<UserProfile> findPotentialMatches(Long userId, int rangeYears, int offset) {
        UserProfile currentUser = getUserProfile(userId);
        if (currentUser == null || currentUser.getAge() == null) {
            return new ArrayList<>();
        }

        String genderCondition = getGenderCondition(currentUser);

        String sql = String.format("""
            SELECT * FROM users 
            WHERE user_id != ? 
            AND is_active = TRUE
            AND %s
            AND age BETWEEN ? AND ?
            AND user_id NOT IN (
                SELECT to_user_id FROM likes WHERE from_user_id = ?
            )
            ORDER BY 
                ABS(age - ?) ASC,
                last_active DESC
            LIMIT 10 OFFSET ?
            """, genderCondition);

        List<UserProfile> matches = new ArrayList<>();

        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            int minAge = Math.max(18, currentUser.getAge() - rangeYears);
            int maxAge = Math.min(100, currentUser.getAge() + rangeYears);

            pstmt.setLong(1, userId);
            pstmt.setInt(2, minAge);
            pstmt.setInt(3, maxAge);
            pstmt.setLong(4, userId);
            pstmt.setInt(5, currentUser.getAge());
            pstmt.setInt(6, offset);

            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                matches.add(extractUserProfile(rs));
            }

        } catch (SQLException e) {
            logger.error("Error finding potential matches for user {}", userId, e);
        }

        return matches;
    }

    public List<UserProfile> findAllPotentialMatches(Long userId, int offset) {
        UserProfile currentUser = getUserProfile(userId);
        if (currentUser == null) {
            return new ArrayList<>();
        }

        String genderCondition = getGenderCondition(currentUser);

        String sql = String.format("""
            SELECT * FROM users 
            WHERE user_id != ? 
            AND is_active = TRUE
            AND %s
            AND user_id NOT IN (
                SELECT to_user_id FROM likes WHERE from_user_id = ?
            )
            ORDER BY user_id ASC
            LIMIT 10 OFFSET ?
            """, genderCondition);

        List<UserProfile> matches = new ArrayList<>();

        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setLong(1, userId);
            pstmt.setLong(2, userId);
            pstmt.setInt(3, offset);

            ResultSet rs = pstmt.executeQuery();

            while (rs.next()) {
                matches.add(extractUserProfile(rs));
            }

        } catch (SQLException e) {
            logger.error("Error finding all potential matches for user {}", userId, e);
        }

        return matches;
    }

    private String getGenderCondition(UserProfile currentUser) {
        if (currentUser.getLookingForGender() == null ||
                currentUser.getLookingForGender() == Gender.ANY) {
            return "gender IN ('MALE', 'FEMALE', 'OTHER')";
        } else {
            return "gender = '" + currentUser.getLookingForGender().name() + "'";
        }
    }

    public void addLike(Long fromUserId, Long toUserId) {
        String sql = "INSERT IGNORE INTO likes (from_user_id, to_user_id) VALUES (?, ?)";

        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setLong(1, fromUserId);
            pstmt.setLong(2, toUserId);
            pstmt.executeUpdate();

            checkForMatch(fromUserId, toUserId);

        } catch (SQLException e) {
            logger.error("Error adding like from {} to {}", fromUserId, toUserId, e);
        }
    }

    private void checkForMatch(Long user1Id, Long user2Id) {
        String sql = """
            SELECT COUNT(*) FROM likes 
            WHERE (from_user_id = ? AND to_user_id = ?) 
            OR (from_user_id = ? AND to_user_id = ?)
            """;

        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setLong(1, user1Id);
            pstmt.setLong(2, user2Id);
            pstmt.setLong(3, user2Id);
            pstmt.setLong(4, user1Id);

            ResultSet rs = pstmt.executeQuery();
            if (rs.next() && rs.getInt(1) == 2) {
                createMatch(user1Id, user2Id);
            }

        } catch (SQLException e) {
            logger.error("Error checking for match", e);
        }
    }

    private void createMatch(Long user1Id, Long user2Id) {
        String sql = "INSERT IGNORE INTO matches (user1_id, user2_id) VALUES (?, ?)";

        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {

            pstmt.setLong(1, Math.min(user1Id, user2Id));
            pstmt.setLong(2, Math.max(user1Id, user2Id));
            pstmt.executeUpdate();

        } catch (SQLException e) {
            logger.error("Error creating match", e);
        }
    }

    public int getUserCount() {
        String sql = "SELECT COUNT(*) FROM users";

        try (Connection conn = dataSource.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {

            if (rs.next()) {
                return rs.getInt(1);
            }

        } catch (SQLException e) {
            logger.error("Error getting user count", e);
        }

        return 0;
    }

    private UserProfile extractUserProfile(ResultSet rs) throws SQLException {
        UserProfile user = new UserProfile();
        user.setUserId(rs.getLong("user_id"));
        user.setChatId(rs.getLong("chat_id"));
        user.setUsername(rs.getString("username"));
        user.setFirstName(rs.getString("first_name"));
        user.setLastName(rs.getString("last_name"));
        user.setAge(rs.getInt("age"));
        if (rs.wasNull()) user.setAge(null);

        try {
            user.setGender(Gender.valueOf(rs.getString("gender")));
        } catch (Exception e) {
            user.setGender(Gender.OTHER);
        }

        user.setCity(rs.getString("city"));
        user.setBio(rs.getString("bio"));

        try {
            user.setLookingForGender(Gender.valueOf(rs.getString("looking_for_gender")));
        } catch (Exception e) {
            user.setLookingForGender(Gender.ANY);
        }

        user.setLookingForAgeMin(rs.getInt("looking_for_age_min"));
        if (rs.wasNull()) user.setLookingForAgeMin(18);

        user.setLookingForAgeMax(rs.getInt("looking_for_age_max"));
        if (rs.wasNull()) user.setLookingForAgeMax(100);

        user.setRegistrationDate(rs.getTimestamp("registration_date") != null ?
                rs.getTimestamp("registration_date").toLocalDateTime() : null);
        user.setLastActive(rs.getTimestamp("last_active") != null ?
                rs.getTimestamp("last_active").toLocalDateTime() : null);
        user.setActive(rs.getBoolean("is_active"));

        return user;
    }

    public void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }
}