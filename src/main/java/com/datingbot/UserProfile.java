package com.datingbot;

import java.time.LocalDateTime;

public class UserProfile {
    private Long userId;
    private Long chatId;
    private String username;
    private String firstName;
    private String lastName;
    private Integer age;
    private Gender gender = Gender.OTHER;
    private String city;
    private String bio;
    private Gender lookingForGender = Gender.ANY;
    private Integer lookingForAgeMin = 18;
    private Integer lookingForAgeMax = 100;
    private LocalDateTime registrationDate;
    private LocalDateTime lastActive;
    private Boolean isActive = true;
    private Integer currentProfileIndex = 0;

    // Getters and Setters
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public Long getChatId() { return chatId; }
    public void setChatId(Long chatId) { this.chatId = chatId; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getFirstName() { return firstName; }
    public void setFirstName(String firstName) { this.firstName = firstName; }

    public String getLastName() { return lastName; }
    public void setLastName(String lastName) { this.lastName = lastName; }

    public Integer getAge() { return age; }
    public void setAge(Integer age) { this.age = age; }

    public Gender getGender() { return gender; }
    public void setGender(Gender gender) { this.gender = gender; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public String getBio() { return bio; }
    public void setBio(String bio) { this.bio = bio; }

    public Gender getLookingForGender() { return lookingForGender; }
    public void setLookingForGender(Gender lookingForGender) { this.lookingForGender = lookingForGender; }

    public Integer getLookingForAgeMin() { return lookingForAgeMin; }
    public void setLookingForAgeMin(Integer lookingForAgeMin) { this.lookingForAgeMin = lookingForAgeMin; }

    public Integer getLookingForAgeMax() { return lookingForAgeMax; }
    public void setLookingForAgeMax(Integer lookingForAgeMax) { this.lookingForAgeMax = lookingForAgeMax; }

    public LocalDateTime getRegistrationDate() { return registrationDate; }
    public void setRegistrationDate(LocalDateTime registrationDate) { this.registrationDate = registrationDate; }

    public LocalDateTime getLastActive() { return lastActive; }
    public void setLastActive(LocalDateTime lastActive) { this.lastActive = lastActive; }

    public Boolean isActive() { return isActive; }
    public void setActive(Boolean active) { isActive = active; }

    public Integer getCurrentProfileIndex() { return currentProfileIndex; }
    public void setCurrentProfileIndex(Integer currentProfileIndex) { this.currentProfileIndex = currentProfileIndex; }
}