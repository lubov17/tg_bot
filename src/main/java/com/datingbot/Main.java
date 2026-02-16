package com.datingbot;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;

public class Main {
    private static final Logger logger = LoggerFactory.getLogger(Main.class);

    public static void main(String[] args) {
        try {
            logger.info("🚀 Starting Dating Bot...");

            // Инициализация базы данных
            DatabaseManager dbManager = new DatabaseManager();

            // Инициализируем таблицы
            dbManager.initializeDatabase();

            // Показываем статистику
            int userCount = dbManager.getUserCount();
            logger.info("📊 Database initialized. Total users: {}", userCount);

            // Запускаем бота
            TelegramBotsApi botsApi = new TelegramBotsApi(DefaultBotSession.class);
            DatingBot datingBot = new DatingBot(dbManager);
            botsApi.registerBot(datingBot);

            logger.info("✅ Dating bot started successfully!");
            logger.info("🤖 Bot username: {}", datingBot.getBotUsername());
            logger.info("💾 Database: {} users", userCount);
            logger.info("📱 Bot is now listening for messages...");

            // Добавляем shutdown hook для graceful shutdown
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                logger.info("Shutting down...");
                dbManager.close();
            }));

        } catch (TelegramApiException e) {
            logger.error("❌ Error registering bot", e);
        } catch (Exception e) {
            logger.error("❌ Error starting application", e);
        }
    }
}