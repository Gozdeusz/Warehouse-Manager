package pl.warehousemanager.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.MovementFilter;
import pl.warehousemanager.model.MovementType;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.StockMovementRepository;
import pl.warehousemanager.testsupport.TestTransactions;

import java.sql.SQLException;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class StockHistoryServiceTest {

    private static final User EMPLOYEE = new User(2, "jkowalski", "Jan Kowalski", Role.EMPLOYEE, true, null);
    private static final LocalDate DAY = LocalDate.of(2026, 12, 8);

    private final StockMovementRepository movements = mock(StockMovementRepository.class);
    private final SessionContext session = new SessionContext();
    private StockHistoryService historyService;

    @BeforeEach
    void setUp() throws SQLException {
        historyService = new StockHistoryService(TestTransactions.withMockedConnection(), movements, session);
        session.start(EMPLOYEE);
    }

    @Test
    void rejectsRangeEndingBeforeItStarts() {
        assertThrows(ValidationException.class,
                () -> historyService.find(new MovementFilter(null, null, DAY, DAY.minusDays(1))));
        verifyNoInteractions(movements);
    }

    @Test
    void passesOneDayRangeToRepository() throws SQLException {
        MovementFilter filter = new MovementFilter(5L, MovementType.DELIVERY, DAY, DAY);

        historyService.find(filter);

        verify(movements).find(any(), eq(filter));
    }

    @Test
    void loggedOutUserCannotReadHistory() {
        session.clear();

        assertThrows(AuthorizationException.class, () -> historyService.find(MovementFilter.ALL));
        verifyNoInteractions(movements);
    }
}
