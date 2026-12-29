package pl.warehousemanager.config;

import com.zaxxer.hikari.HikariDataSource;
import pl.warehousemanager.repository.DeliveryRepository;
import pl.warehousemanager.repository.DictionaryRepository;
import pl.warehousemanager.repository.OrderRepository;
import pl.warehousemanager.repository.ProductRepository;
import pl.warehousemanager.repository.StatisticsRepository;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.repository.SupplierRepository;
import pl.warehousemanager.repository.TransactionRunner;
import pl.warehousemanager.repository.UserRepository;
import pl.warehousemanager.service.AuthService;
import pl.warehousemanager.service.DeliveryService;
import pl.warehousemanager.service.DictionaryService;
import pl.warehousemanager.service.OrderService;
import pl.warehousemanager.service.PasswordHasher;
import pl.warehousemanager.service.ProductService;
import pl.warehousemanager.service.SessionContext;
import pl.warehousemanager.service.StatisticsService;
import pl.warehousemanager.service.StockHistoryService;
import pl.warehousemanager.service.SupplierService;
import pl.warehousemanager.service.UserService;
import pl.warehousemanager.ui.DashboardController;
import pl.warehousemanager.ui.DeliveriesController;
import pl.warehousemanager.ui.LoginController;
import pl.warehousemanager.ui.MainController;
import pl.warehousemanager.ui.Navigator;
import pl.warehousemanager.ui.OrderListController;
import pl.warehousemanager.ui.ProductsController;
import pl.warehousemanager.ui.SettingsController;
import pl.warehousemanager.ui.StatisticsController;
import pl.warehousemanager.ui.StockHistoryController;
import pl.warehousemanager.ui.SuppliersController;
import pl.warehousemanager.ui.UsersController;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** Creates the application's objects once and hands them to the JavaFX controllers. */
public final class AppContext implements AutoCloseable {

    private final HikariDataSource dataSource;
    private final CompletableFuture<Void> database;
    private final Map<Class<?>, Function<Navigator, Object>> controllers;

    private AppContext(HikariDataSource dataSource, TransactionRunner transactions, UserRepository users,
                       CompletableFuture<Void> database) {
        this.dataSource = dataSource;
        this.database = database;
        SessionContext session = new SessionContext();
        PasswordHasher passwordHasher = new PasswordHasher();
        DictionaryRepository dictionaries = new DictionaryRepository();
        SupplierRepository suppliers = new SupplierRepository();
        ProductRepository products = new ProductRepository();
        StockMovementRepository movements = new StockMovementRepository();
        OrderRepository orders = new OrderRepository();

        AuthService authService = new AuthService(transactions, users, passwordHasher, session);
        UserService userService = new UserService(transactions, users, passwordHasher, session);
        DictionaryService dictionaryService = new DictionaryService(transactions, dictionaries, session);
        SupplierService supplierService = new SupplierService(transactions, suppliers, session);
        ProductService productService = new ProductService(transactions, products, dictionaries, session);
        DeliveryService deliveryService = new DeliveryService(transactions, suppliers, products,
                new DeliveryRepository(), movements, session);
        StockHistoryService historyService = new StockHistoryService(transactions, movements, session);
        OrderService orderService = new OrderService(transactions, orders, products, movements, session);
        StatisticsService statisticsService = new StatisticsService(transactions, new StatisticsRepository(),
                products, orders, movements, session);

        // A new view registers its controller here.
        controllers = Map.ofEntries(
                controller(LoginController.class, navigator -> new LoginController(authService, database, navigator)),
                controller(MainController.class, navigator -> new MainController(authService, session, navigator)),
                controller(DashboardController.class, navigator -> new DashboardController(statisticsService)),
                controller(UsersController.class, navigator -> new UsersController(userService, session, navigator)),
                controller(ProductsController.class,
                        navigator -> new ProductsController(productService, dictionaryService, session)),
                controller(DeliveriesController.class,
                        navigator -> new DeliveriesController(deliveryService, supplierService, productService,
                                navigator)),
                controller(StockHistoryController.class, navigator -> new StockHistoryController(historyService)),
                controller(OrderListController.class,
                        navigator -> new OrderListController(orderService, productService, navigator)),
                controller(StatisticsController.class,
                        navigator -> new StatisticsController(statisticsService, dictionaryService)),
                controller(SettingsController.class, navigator -> new SettingsController(dictionaryService, navigator)),
                controller(SuppliersController.class, navigator -> new SuppliersController(supplierService)));
    }

    /** Creates the objects at once and prepares the database in the background, see {@link #database()}. */
    public static AppContext start(AppConfig config) {
        HikariDataSource dataSource = DataSourceFactory.create(config);
        TransactionRunner transactions = new TransactionRunner(dataSource);
        UserRepository users = new UserRepository();
        CompletableFuture<Void> database = CompletableFuture.runAsync(() -> {
            DatabaseMigration.migrate(dataSource);
            new InitialDataLoader(transactions, users).loadIfEmpty(config.adminPassword(), config.demo());
            transactions.inTransaction(new OrderRepository()::expireOverdue);
        });
        return new AppContext(dataSource, transactions, users, database);
    }

    /**
     * Completed once the schema is migrated, the initial data is loaded and overdue reservations are ended; fails when
     * the database cannot be used.
     */
    public CompletableFuture<Void> database() {
        return database;
    }

    private static Map.Entry<Class<?>, Function<Navigator, Object>> controller(Class<?> type,
                                                                          Function<Navigator, Object> factory) {
        return Map.entry(type, factory);
    }

    /** Controller factory for FXMLLoader. */
    public Object createController(Class<?> type, Navigator navigator) {
        Function<Navigator, Object> factory = controllers.get(type);
        if (factory == null) {
            throw new IllegalArgumentException("No controller registered for " + type.getName());
        }
        return factory.apply(navigator);
    }

    /** Waits for the preparation of the database: a migration broken off would leave the schema half changed. */
    @Override
    public void close() {
        database.handle((prepared, error) -> prepared).join();
        dataSource.close();
    }
}
