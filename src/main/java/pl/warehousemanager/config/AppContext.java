package pl.warehousemanager.config;

import com.zaxxer.hikari.HikariDataSource;
import pl.warehousemanager.repository.DeliveryRepository;
import pl.warehousemanager.repository.DictionaryRepository;
import pl.warehousemanager.repository.OrderRepository;
import pl.warehousemanager.repository.ProductRepository;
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
import pl.warehousemanager.service.StockHistoryService;
import pl.warehousemanager.service.SupplierService;
import pl.warehousemanager.service.UserService;
import pl.warehousemanager.ui.DeliveriesController;
import pl.warehousemanager.ui.DictionariesController;
import pl.warehousemanager.ui.LoginController;
import pl.warehousemanager.ui.MainController;
import pl.warehousemanager.ui.Navigator;
import pl.warehousemanager.ui.OrdersController;
import pl.warehousemanager.ui.ProductsController;
import pl.warehousemanager.ui.StockHistoryController;
import pl.warehousemanager.ui.SuppliersController;
import pl.warehousemanager.ui.UsersController;

import java.util.Map;
import java.util.function.Function;

/** Creates the application's objects once and hands them to the JavaFX controllers. */
public final class AppContext implements AutoCloseable {

    private final HikariDataSource dataSource;
    private final Map<Class<?>, Function<Navigator, Object>> controllers;

    private AppContext(HikariDataSource dataSource, TransactionRunner transactions, UserRepository users) {
        this.dataSource = dataSource;
        SessionContext session = new SessionContext();
        PasswordHasher passwordHasher = new PasswordHasher();
        DictionaryRepository dictionaries = new DictionaryRepository();
        SupplierRepository suppliers = new SupplierRepository();
        ProductRepository products = new ProductRepository();
        StockMovementRepository movements = new StockMovementRepository();

        AuthService authService = new AuthService(transactions, users, passwordHasher, session);
        UserService userService = new UserService(transactions, users, passwordHasher, session);
        DictionaryService dictionaryService = new DictionaryService(transactions, dictionaries, session);
        SupplierService supplierService = new SupplierService(transactions, suppliers, session);
        ProductService productService = new ProductService(transactions, products, dictionaries, session);
        DeliveryService deliveryService = new DeliveryService(transactions, suppliers, products,
                new DeliveryRepository(), movements, session);
        StockHistoryService historyService = new StockHistoryService(transactions, movements, session);
        OrderService orderService = new OrderService(transactions, new OrderRepository(), products, movements,
                session);

        // A new view registers its controller here.
        controllers = Map.of(
                LoginController.class, navigator -> new LoginController(authService, navigator),
                MainController.class, navigator -> new MainController(authService, session, navigator),
                UsersController.class, navigator -> new UsersController(userService, session, navigator),
                ProductsController.class, navigator -> new ProductsController(productService, dictionaryService, session),
                DeliveriesController.class, navigator -> new DeliveriesController(deliveryService, supplierService,
                        productService),
                StockHistoryController.class, navigator -> new StockHistoryController(historyService, productService),
                OrdersController.class, navigator -> new OrdersController(orderService, productService, navigator),
                DictionariesController.class, navigator -> new DictionariesController(dictionaryService, navigator),
                SuppliersController.class, navigator -> new SuppliersController(supplierService));
    }

    /** Connects to the database, migrates the schema, loads the initial data and ends overdue reservations. */
    public static AppContext start(AppConfig config) {
        HikariDataSource dataSource = DataSourceFactory.create(config);
        try {
            DatabaseMigration.migrate(dataSource);
            TransactionRunner transactions = new TransactionRunner(dataSource);
            UserRepository users = new UserRepository();
            new InitialDataLoader(transactions, users).loadIfEmpty(config.demo());
            transactions.inTransaction(new OrderRepository()::expireOverdue);
            return new AppContext(dataSource, transactions, users);
        } catch (RuntimeException e) {
            dataSource.close();
            throw e;
        }
    }

    /** Controller factory for FXMLLoader. */
    public Object createController(Class<?> type, Navigator navigator) {
        Function<Navigator, Object> factory = controllers.get(type);
        if (factory == null) {
            throw new IllegalArgumentException("No controller registered for " + type.getName());
        }
        return factory.apply(navigator);
    }

    @Override
    public void close() {
        dataSource.close();
    }
}
