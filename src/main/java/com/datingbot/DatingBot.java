package com.datingbot;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.KeyboardRow;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

import java.io.InputStream;
import java.util.*;

public class DatingBot extends TelegramLongPollingBot {
    private static final Logger logger = LoggerFactory.getLogger(DatingBot.class);
    private final DatabaseManager dbManager;
    private final String botUsername;
    private final String botToken;
    private final Map<Long, String> userEditingState = new HashMap<>();

    // Простое хранилище состояний пользователей
    private static class UserSearchState {
        List<UserProfile> loadedProfiles = new ArrayList<>();
        int currentIndex = 0;
        Set<Long> skippedProfiles = new HashSet<>();
        Set<Long> likedProfiles = new HashSet<>();
        int searchRange = 5;

        void reset() {
            loadedProfiles.clear();
            currentIndex = 0;
        }

        boolean hasNext() {
            return currentIndex < loadedProfiles.size();
        }

        UserProfile getCurrent() {
            if (currentIndex < loadedProfiles.size()) {
                return loadedProfiles.get(currentIndex);
            }
            return null;
        }

        void next() {
            currentIndex++;
        }

        boolean isProfileAvailable(UserProfile profile) {
            return !skippedProfiles.contains(profile.getUserId()) &&
                    !likedProfiles.contains(profile.getUserId());
        }
    }

    private final Map<Long, UserSearchState> searchStates = new HashMap<>();

    public DatingBot(DatabaseManager dbManager) {
        this.dbManager = dbManager;

        Properties config = loadConfig();
        this.botUsername = config.getProperty("bot.username");
        this.botToken = config.getProperty("bot.token");

        logger.info("Bot initialized with username: {}", botUsername);
    }

    private Properties loadConfig() {
        Properties config = new Properties();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream("bot.properties")) {
            if (input == null) {
                logger.error("Sorry, unable to find bot.properties");
                throw new RuntimeException("Configuration file not found");
            }
            config.load(input);
        } catch (Exception e) {
            logger.error("Error loading configuration", e);
            throw new RuntimeException("Failed to load configuration", e);
        }
        return config;
    }

    @Override
    public void onUpdateReceived(Update update) {
        if (update.hasMessage() && update.getMessage().hasText()) {
            handleMessage(update.getMessage());
        }
    }

    private void handleMessage(org.telegram.telegrambots.meta.api.objects.Message message) {
        Long userId = message.getFrom().getId();
        Long chatId = message.getChatId();
        String text = message.getText();

        logger.info("Message from user {}: '{}'", userId, text);

        // Основные команды и кнопки меню
        if (text.equals("/start")) {
            sendWelcomeMessage(chatId, message.getFrom());
        } else if (text.equals("/menu") || text.equals("📋 Главное меню")) {
            showMainMenu(chatId);
        } else if (text.equals("/profile") || text.equals("👤 Профиль") || text.equals("👤 Посмотреть профиль")) {
            showProfile(userId, chatId);
        } else if (text.equals("/search") || text.equals("🔍 Поиск") || text.equals("🔍 Начать поиск")) {
            startNewSearch(userId, chatId);
        } else if (text.equals("/edit") || text.equals("✏️ Редактировать") || text.equals("✏️ Редактировать профиль")) {
            startProfileEditing(userId, chatId);
        } else if (text.equals("/help") || text.equals("ℹ️ Помощь")) {
            sendHelpMessage(chatId);
        } else if (text.equals("❤️ Лайк")) {
            handleLikeAction(userId, chatId);
        } else if (text.equals("🚫 Пропустить")) {
            handleSkipAction(userId, chatId);
        } else if (text.equals("➡️ Следующая анкета") || text.equals("➡️ Следующая")) {
            handleNextProfile(userId, chatId);
        }
        // Кнопки редактирования профиля
        else if (text.equals("1️⃣ Имя")) {
            askForName(userId, chatId);
        } else if (text.equals("2️⃣ Возраст")) {
            askForAge(userId, chatId);
        } else if (text.equals("3️⃣ Город")) {
            askForCity(userId, chatId);
        } else if (text.equals("4️⃣ Пол")) {
            askForGender(userId, chatId);
        } else if (text.equals("5️⃣ Кого ищу")) {
            askForLookingFor(userId, chatId);
        } else if (text.equals("6️⃣ О себе")) {
            askForBio(userId, chatId);
        }
        // Выбор пола
        else if (text.equals("👨 Мужской")) {
            updateGender(userId, chatId, Gender.MALE);
        } else if (text.equals("👩 Женский")) {
            updateGender(userId, chatId, Gender.FEMALE);
        } else if (text.equals("🔸 Другой")) {
            updateGender(userId, chatId, Gender.OTHER);
        }
        // Выбор "кого ищу"
        else if (text.equals("👨 Мужчину")) {
            updateLookingFor(userId, chatId, Gender.MALE);
        } else if (text.equals("👩 Женщину")) {
            updateLookingFor(userId, chatId, Gender.FEMALE);
        } else if (text.equals("👥 Любого")) {
            updateLookingFor(userId, chatId, Gender.ANY);
        }
        else if (text.equals("↩️ Назад")) {
            userEditingState.remove(userId);
            startProfileEditing(userId, chatId);
        }
        else {
            // Проверяем редактирование профиля
            if (isEditingProfile(userId, text)) {
                handleProfileInput(userId, chatId, text);
            } else {
                sendMessageWithMenu(chatId,
                        "Я не понимаю эту команду. Используйте меню ниже для навигации.",
                        createMainMenuKeyboard());
            }
        }
    }

    private boolean isEditingProfile(Long userId, String text) {
        return userEditingState.containsKey(userId);
    }

    private void handleProfileInput(Long userId, Long chatId, String text) {
        String state = userEditingState.get(userId);

        if (state == null) {
            userEditingState.remove(userId);
            sendMessageWithMenu(chatId, "Редактирование отменено.", createMainMenuKeyboard());
            return;
        }

        UserProfile profile = dbManager.getUserProfile(userId);
        if (profile == null) {
            userEditingState.remove(userId);
            sendMessageWithMenu(chatId, "Профиль не найден.", createMainMenuKeyboard());
            return;
        }

        boolean updated = false;

        switch (state) {
            case "editing_name":
                String[] nameParts = text.split(" ", 2);
                if (nameParts.length >= 1) {
                    profile.setFirstName(nameParts[0]);
                    if (nameParts.length > 1) {
                        profile.setLastName(nameParts[1]);
                    }
                    updated = true;
                }
                break;

            case "editing_age":
                try {
                    int age = Integer.parseInt(text);
                    if (age >= 18 && age <= 100) {
                        profile.setAge(age);
                        updated = true;
                    } else {
                        sendMessage(chatId, "Возраст должен быть от 18 до 100 лет. Попробуйте снова:");
                        return;
                    }
                } catch (NumberFormatException e) {
                    sendMessage(chatId, "Пожалуйста, введите число. Попробуйте снова:");
                    return;
                }
                break;

            case "editing_city":
                profile.setCity(text);
                updated = true;
                break;

            case "editing_bio":
                profile.setBio(text);
                updated = true;
                break;
        }

        if (updated) {
            dbManager.saveOrUpdateUser(profile);
            sendMessageWithMenu(chatId, "✅ Данные успешно обновлены!", createMainMenuKeyboard());
        }

        userEditingState.remove(userId);
    }

    private void updateGender(Long userId, Long chatId, Gender gender) {
        UserProfile profile = dbManager.getUserProfile(userId);
        if (profile != null) {
            profile.setGender(gender);
            dbManager.saveOrUpdateUser(profile);
            userEditingState.remove(userId);
            sendMessageWithMenu(chatId,
                    "✅ Пол успешно обновлен на: " + gender.getDisplayName(),
                    createMainMenuKeyboard());
        }
    }

    private void updateLookingFor(Long userId, Long chatId, Gender gender) {
        UserProfile profile = dbManager.getUserProfile(userId);
        if (profile != null) {
            profile.setLookingForGender(gender);
            dbManager.saveOrUpdateUser(profile);
            userEditingState.remove(userId);
            sendMessageWithMenu(chatId,
                    "✅ Теперь вы ищете: " + gender.getDisplayName(),
                    createMainMenuKeyboard());
        }
    }

    private void sendWelcomeMessage(Long chatId, org.telegram.telegrambots.meta.api.objects.User user) {
        UserProfile userProfile = new UserProfile();
        userProfile.setUserId(user.getId());
        userProfile.setChatId(chatId);
        userProfile.setUsername(user.getUserName());
        userProfile.setFirstName(user.getFirstName());
        userProfile.setLastName(user.getLastName());
        userProfile.setActive(true);

        dbManager.saveOrUpdateUser(userProfile);

        String welcomeText = """
            👋 *Добро пожаловать в бот для знакомств!*
            
            Здесь вы можете найти интересных людей для общения и знакомств.
            
            *Основные возможности:*
            📝 Создать/редактировать профиль
            🔍 Искать анкеты по критериям
            ❤️ Ставить лайки интересным людям
            💌 Общаться при взаимной симпатии
            
            *Используйте меню ниже для навигации:*
            """;

        sendMessageWithMenu(chatId, welcomeText, createMainMenuKeyboard());
    }

    private void showMainMenu(Long chatId) {
        String menuText = """
            📋 *Главное меню*
            
            Выберите действие:
            """;

        sendMessageWithMenu(chatId, menuText, createMainMenuKeyboard());
    }

    private void sendHelpMessage(Long chatId) {
        String helpText = """
            ℹ️ *Помощь*
            
            *Доступные команды:*
            /start - Начать работу с ботом
            /menu - Показать главное меню
            /profile - Показать ваш профиль
            /edit - Редактировать профиль
            /search - Начать поиск анкет
            /help - Показать это сообщение
            
            *Как пользоваться:*
            1. Создайте профиль с помощью "✏️ Редактировать"
            2. Начните поиск с помощью "🔍 Поиск"
            3. Просматривайте анкеты и ставьте лайки
            4. При взаимной симпатии сможете общаться
            
            *При возникновении проблем:*
            - Убедитесь, что заполнили профиль
            - Проверьте критерии поиска в профиле
            - Если не находите анкеты, расширьте критерии
            """;

        sendMessageWithMenu(chatId, helpText, createMainMenuKeyboard());
    }

    private void sendMessageWithMenu(Long chatId, String text, ReplyKeyboardMarkup keyboard) {
        SendMessage message = new SendMessage();
        message.setChatId(chatId.toString());
        message.setText(text);
        message.setParseMode("Markdown");
        message.setReplyMarkup(keyboard);

        try {
            execute(message);
        } catch (TelegramApiException e) {
            logger.error("Error sending message to chat {}", chatId, e);
        }
    }

    private void sendMessage(Long chatId, String text) {
        SendMessage message = new SendMessage();
        message.setChatId(chatId.toString());
        message.setText(text);

        try {
            execute(message);
        } catch (TelegramApiException e) {
            logger.error("Error sending message", e);
        }
    }

    private ReplyKeyboardMarkup createMainMenuKeyboard() {
        ReplyKeyboardMarkup keyboardMarkup = new ReplyKeyboardMarkup();
        keyboardMarkup.setResizeKeyboard(true);
        keyboardMarkup.setOneTimeKeyboard(false);

        List<KeyboardRow> keyboard = new ArrayList<>();

        KeyboardRow row1 = new KeyboardRow();
        row1.add("👤 Профиль");
        row1.add("🔍 Поиск");

        KeyboardRow row2 = new KeyboardRow();
        row2.add("✏️ Редактировать");
        row2.add("ℹ️ Помощь");

        keyboard.add(row1);
        keyboard.add(row2);

        keyboardMarkup.setKeyboard(keyboard);
        return keyboardMarkup;
    }

    private void showProfile(Long userId, Long chatId) {
        UserProfile profile = dbManager.getUserProfile(userId);

        if (profile == null) {
            sendMessageWithMenu(chatId,
                    "Профиль не найден. Используйте /start для создания профиля.",
                    createMainMenuKeyboard());
            return;
        }

        String profileText = String.format("""
            👤 *Ваш профиль*
            
            *Имя:* %s %s
            *Возраст:* %s
            *Город:* %s
            *Пол:* %s
            *Ищу:* %s
            *Возрастной диапазон:* %d-%d
            
            *О себе:*
            %s
            
            *Статус:* %s
            """,
                profile.getFirstName(),
                profile.getLastName() != null ? profile.getLastName() : "",
                profile.getAge() != null ? profile.getAge().toString() : "Не указан",
                profile.getCity() != null && !profile.getCity().isEmpty() ? profile.getCity() : "Не указан",
                profile.getGender().getDisplayName(),
                profile.getLookingForGender().getDisplayName(),
                profile.getLookingForAgeMin(),
                profile.getLookingForAgeMax(),
                profile.getBio() != null && !profile.getBio().isEmpty() ? profile.getBio() : "Не указано",
                profile.isActive() ? "✅ Активен" : "❌ Не активен"
        );

        SendMessage message = new SendMessage();
        message.setChatId(chatId.toString());
        message.setText(profileText);
        message.setParseMode("Markdown");
        message.setReplyMarkup(createProfileActionsKeyboard());

        try {
            execute(message);
        } catch (TelegramApiException e) {
            logger.error("Error showing profile for user {}", userId, e);
        }
    }

    private ReplyKeyboardMarkup createProfileActionsKeyboard() {
        ReplyKeyboardMarkup keyboardMarkup = new ReplyKeyboardMarkup();
        keyboardMarkup.setResizeKeyboard(true);
        keyboardMarkup.setOneTimeKeyboard(false);

        List<KeyboardRow> keyboard = new ArrayList<>();

        KeyboardRow row1 = new KeyboardRow();
        row1.add("✏️ Редактировать профиль");
        row1.add("🔍 Начать поиск");

        KeyboardRow row2 = new KeyboardRow();
        row2.add("📋 Главное меню");

        keyboard.add(row1);
        keyboard.add(row2);

        keyboardMarkup.setKeyboard(keyboard);
        return keyboardMarkup;
    }

    private void startNewSearch(Long userId, Long chatId) {
        UserProfile currentUser = dbManager.getUserProfile(userId);

        if (currentUser == null || currentUser.getAge() == null) {
            sendMessageWithMenu(chatId,
                    "⚠️ Для начала поиска нужно заполнить профиль.\n" +
                            "Используйте '✏️ Редактировать' чтобы указать возраст и другие данные.",
                    createMainMenuKeyboard());
            return;
        }

        // Создаем или сбрасываем состояние поиска
        UserSearchState state = new UserSearchState();
        searchStates.put(userId, state);

        // Загружаем первые анкеты
        loadMoreProfiles(userId, 0);

        // Показываем первую анкету
        showCurrentProfile(userId, chatId);
    }

    private void loadMoreProfiles(Long userId, int offset) {
        UserSearchState state = searchStates.get(userId);
        if (state == null) return;

        // Загружаем анкеты из основного диапазона
        List<UserProfile> matches = dbManager.findPotentialMatches(userId, state.searchRange, offset);

        // Если мало анкет, загружаем все подряд
        if (matches.size() < 5) {
            matches.addAll(dbManager.findAllPotentialMatches(userId, offset));
        }

        // Фильтруем уже обработанные анкеты
        for (UserProfile profile : matches) {
            if (state.isProfileAvailable(profile)) {
                state.loadedProfiles.add(profile);
            }
        }

        logger.info("Loaded {} profiles for user {}", state.loadedProfiles.size(), userId);
    }

    private void showCurrentProfile(Long userId, Long chatId) {
        UserSearchState state = searchStates.get(userId);
        if (state == null) {
            sendMessage(chatId, "Сначала начните поиск.");
            return;
        }

        // Если нет анкет, загружаем еще
        if (!state.hasNext()) {
            loadMoreProfiles(userId, state.loadedProfiles.size());
        }

        // Если все еще нет анкет
        if (!state.hasNext()) {
            sendMessageWithMenu(chatId,
                    "😔 Больше нет доступных анкет.\n" +
                            "Попробуйте позже или измените критерии поиска.",
                    createMainMenuKeyboard());
            return;
        }

        UserProfile profile = state.getCurrent();
        showProfileCard(chatId, profile, state.currentIndex + 1, state.loadedProfiles.size());
    }

    private void showProfileCard(Long chatId, UserProfile profile, int currentNumber, int totalCount) {
        String profileText = String.format("""
            👤 *Анкета %d/%d*
            
            *Имя:* %s %s
            *Возраст:* %d
            *Город:* %s
            *О себе:*
            %s
            
            Выберите действие:
            """,
                currentNumber,
                totalCount,
                profile.getFirstName(),
                profile.getLastName() != null ? profile.getLastName() : "",
                profile.getAge(),
                profile.getCity() != null && !profile.getCity().isEmpty() ? profile.getCity() : "Не указан",
                profile.getBio() != null && !profile.getBio().isEmpty() ? profile.getBio() : "Не указано"
        );

        SendMessage message = new SendMessage();
        message.setChatId(chatId.toString());
        message.setText(profileText);
        message.setParseMode("Markdown");
        message.setReplyMarkup(createSearchActionsKeyboard());

        try {
            execute(message);
        } catch (TelegramApiException e) {
            logger.error("Error showing profile card", e);
        }
    }

    private ReplyKeyboardMarkup createSearchActionsKeyboard() {
        ReplyKeyboardMarkup keyboardMarkup = new ReplyKeyboardMarkup();
        keyboardMarkup.setResizeKeyboard(true);
        keyboardMarkup.setOneTimeKeyboard(false);

        List<KeyboardRow> keyboard = new ArrayList<>();

        KeyboardRow row1 = new KeyboardRow();
        row1.add("❤️ Лайк");
        row1.add("🚫 Пропустить");

        KeyboardRow row2 = new KeyboardRow();
        row2.add("➡️ Следующая анкета");
        row2.add("📋 Главное меню");

        keyboard.add(row1);
        keyboard.add(row2);

        keyboardMarkup.setKeyboard(keyboard);
        return keyboardMarkup;
    }

    private void handleLikeAction(Long userId, Long chatId) {
        UserSearchState state = searchStates.get(userId);
        if (state == null || !state.hasNext()) {
            sendMessage(chatId, "Сначала просмотрите анкету.");
            return;
        }

        UserProfile currentProfile = state.getCurrent();
        if (currentProfile == null) {
            sendMessage(chatId, "Ошибка: анкета не найдена.");
            return;
        }

        // Ставим лайк
        dbManager.addLike(userId, currentProfile.getUserId());

        // Добавляем в лайкнутые
        state.likedProfiles.add(currentProfile.getUserId());

        // Удаляем текущую анкету из списка
        state.loadedProfiles.remove(state.currentIndex);

        sendMessage(chatId, "❤️ Вы поставили лайк!");

        // Если удалили последнюю анкету, корректируем индекс
        if (state.currentIndex >= state.loadedProfiles.size()) {
            state.currentIndex = Math.max(0, state.loadedProfiles.size() - 1);
        }

        // Показываем следующую анкету
        showCurrentProfile(userId, chatId);
    }

    private void handleSkipAction(Long userId, Long chatId) {
        UserSearchState state = searchStates.get(userId);
        if (state == null || !state.hasNext()) {
            sendMessage(chatId, "Сначала просмотрите анкету.");
            return;
        }

        UserProfile currentProfile = state.getCurrent();

        // Добавляем в пропущенные
        state.skippedProfiles.add(currentProfile.getUserId());

        // Удаляем текущую анкету из списка
        state.loadedProfiles.remove(state.currentIndex);

        sendMessage(chatId, "🚫 Анкета пропущена и больше не будет показана.");

        // Если удалили последнюю анкету, корректируем индекс
        if (state.currentIndex >= state.loadedProfiles.size()) {
            state.currentIndex = Math.max(0, state.loadedProfiles.size() - 1);
        }

        // Показываем следующую анкету
        showCurrentProfile(userId, chatId);
    }

    private void handleNextProfile(Long userId, Long chatId) {
        UserSearchState state = searchStates.get(userId);
        if (state == null) {
            sendMessage(chatId, "Сначала начните поиск.");
            return;
        }

        // Просто переходим к следующей анкете, не удаляя текущую
        state.next();

        // Если вышли за пределы, загружаем еще
        if (!state.hasNext()) {
            loadMoreProfiles(userId, state.loadedProfiles.size());
        }

        sendMessage(chatId, "➡️ Показываю следующую анкету...");
        showCurrentProfile(userId, chatId);
    }

    private void startProfileEditing(Long userId, Long chatId) {
        String editText = """
            ✏️ *Редактирование профиля*
            
            Выберите, что хотите изменить:
            
            1. *Имя и фамилия* - Ваше имя
            2. *Возраст* - Сколько вам лет
            3. *Город* - Где вы живете
            4. *Пол* - Ваш пол
            5. *Кого ищу* - Кого хотите найти
            6. *О себе* - Расскажите о себе
            
            Введите номер пункта для редактирования или выберите действие ниже:
            """;

        SendMessage message = new SendMessage();
        message.setChatId(chatId.toString());
        message.setText(editText);
        message.setParseMode("Markdown");
        message.setReplyMarkup(createEditProfileKeyboard());

        try {
            execute(message);
        } catch (TelegramApiException e) {
            logger.error("Error starting profile editing", e);
        }
    }

    private ReplyKeyboardMarkup createEditProfileKeyboard() {
        ReplyKeyboardMarkup keyboardMarkup = new ReplyKeyboardMarkup();
        keyboardMarkup.setResizeKeyboard(true);
        keyboardMarkup.setOneTimeKeyboard(false);

        List<KeyboardRow> keyboard = new ArrayList<>();

        KeyboardRow row1 = new KeyboardRow();
        row1.add("1️⃣ Имя");
        row1.add("2️⃣ Возраст");
        row1.add("3️⃣ Город");

        KeyboardRow row2 = new KeyboardRow();
        row2.add("4️⃣ Пол");
        row2.add("5️⃣ Кого ищу");
        row2.add("6️⃣ О себе");

        KeyboardRow row3 = new KeyboardRow();
        row3.add("👤 Посмотреть профиль");
        row3.add("📋 Главное меню");

        keyboard.add(row1);
        keyboard.add(row2);
        keyboard.add(row3);

        keyboardMarkup.setKeyboard(keyboard);
        return keyboardMarkup;
    }

    private void askForName(Long userId, Long chatId) {
        userEditingState.put(userId, "editing_name");
        sendMessage(chatId, "Введите ваше имя и фамилию (например: Иван Иванов):");
    }

    private void askForAge(Long userId, Long chatId) {
        userEditingState.put(userId, "editing_age");
        sendMessage(chatId, "Сколько вам лет? (от 18 до 100):");
    }

    private void askForCity(Long userId, Long chatId) {
        userEditingState.put(userId, "editing_city");
        sendMessage(chatId, "В каком городе вы живете?:");
    }

    private void askForGender(Long userId, Long chatId) {
        SendMessage message = new SendMessage();
        message.setChatId(chatId.toString());
        message.setText("Выберите ваш пол:");

        ReplyKeyboardMarkup keyboardMarkup = new ReplyKeyboardMarkup();
        keyboardMarkup.setResizeKeyboard(true);

        List<KeyboardRow> keyboard = new ArrayList<>();

        KeyboardRow row1 = new KeyboardRow();
        row1.add("👨 Мужской");
        row1.add("👩 Женский");
        row1.add("🔸 Другой");

        KeyboardRow row2 = new KeyboardRow();
        row2.add("↩️ Назад");

        keyboard.add(row1);
        keyboard.add(row2);

        keyboardMarkup.setKeyboard(keyboard);
        message.setReplyMarkup(keyboardMarkup);

        try {
            execute(message);
            userEditingState.put(userId, "editing_gender");
        } catch (TelegramApiException e) {
            logger.error("Error asking for gender", e);
        }
    }

    private void askForLookingFor(Long userId, Long chatId) {
        SendMessage message = new SendMessage();
        message.setChatId(chatId.toString());
        message.setText("Кого вы ищете?:");

        ReplyKeyboardMarkup keyboardMarkup = new ReplyKeyboardMarkup();
        keyboardMarkup.setResizeKeyboard(true);

        List<KeyboardRow> keyboard = new ArrayList<>();

        KeyboardRow row1 = new KeyboardRow();
        row1.add("👨 Мужчину");
        row1.add("👩 Женщину");
        row1.add("👥 Любого");

        KeyboardRow row2 = new KeyboardRow();
        row2.add("↩️ Назад");

        keyboard.add(row1);
        keyboard.add(row2);

        keyboardMarkup.setKeyboard(keyboard);
        message.setReplyMarkup(keyboardMarkup);

        try {
            execute(message);
            userEditingState.put(userId, "editing_looking_for");
        } catch (TelegramApiException e) {
            logger.error("Error asking for looking for", e);
        }
    }

    private void askForBio(Long userId, Long chatId) {
        userEditingState.put(userId, "editing_bio");
        sendMessage(chatId, "Расскажите о себе (интересы, хобби, чем занимаетесь):");
    }

    @Override
    public String getBotUsername() {
        return botUsername;
    }

    @Override
    public String getBotToken() {
        return botToken;
    }
}