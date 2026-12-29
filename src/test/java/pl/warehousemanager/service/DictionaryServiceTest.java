package pl.warehousemanager.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pl.warehousemanager.exception.AuthorizationException;
import pl.warehousemanager.exception.ValidationException;
import pl.warehousemanager.model.DictionaryItem;
import pl.warehousemanager.model.DictionaryType;
import pl.warehousemanager.model.Role;
import pl.warehousemanager.model.User;
import pl.warehousemanager.repository.DictionaryRepository;
import pl.warehousemanager.testsupport.TestTransactions;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DictionaryServiceTest {

    private static final User ADMIN = new User(1, "admin", "Główny administrator", Role.ADMIN, true, null);
    private static final User EMPLOYEE = new User(2, "jkowalski", "Jan Kowalski", Role.EMPLOYEE, true, null);
    private static final DictionaryItem SMALL_APPLIANCES = new DictionaryItem(3, "Małe AGD", true);
    private static final DictionaryItem LARGE_APPLIANCES = new DictionaryItem(4, "Duże AGD", false);

    private final DictionaryRepository dictionaries = mock(DictionaryRepository.class);
    private final SessionContext session = new SessionContext();
    private DictionaryService dictionaryService;

    @BeforeEach
    void setUp() throws SQLException {
        dictionaryService = new DictionaryService(TestTransactions.withMockedConnection(), dictionaries, session);
        session.start(ADMIN);
        when(dictionaries.findById(any(), eq(DictionaryType.CATEGORY), eq(4L)))
                .thenReturn(Optional.of(LARGE_APPLIANCES));
    }

    @Test
    void employeeCanReadButNotChangeDictionaries() throws SQLException {
        session.start(EMPLOYEE);
        when(dictionaries.findAll(any(), eq(DictionaryType.CATEGORY)))
                .thenReturn(List.of(SMALL_APPLIANCES, LARGE_APPLIANCES));

        assertEquals(List.of(SMALL_APPLIANCES), dictionaryService.findActive(DictionaryType.CATEGORY));
        assertThrows(AuthorizationException.class, () -> dictionaryService.add(DictionaryType.CATEGORY, "Konsole"));
        assertThrows(AuthorizationException.class,
                () -> dictionaryService.rename(DictionaryType.CATEGORY, 4, "Konsole"));
        assertThrows(AuthorizationException.class, () -> dictionaryService.setActive(DictionaryType.CATEGORY, 4, true));
        verify(dictionaries, never()).insert(any(), any(), any());
        verify(dictionaries, never()).updateName(any(), any(), anyLong(), any());
        verify(dictionaries, never()).updateActive(any(), any(), anyLong(), anyBoolean());
    }

    @Test
    void addTrimsNameAndCreatesActiveItem() throws SQLException {
        when(dictionaries.insert(any(), eq(DictionaryType.MANUFACTURER), eq("Audiora"))).thenReturn(5L);

        assertEquals(new DictionaryItem(5, "Audiora", true),
                dictionaryService.add(DictionaryType.MANUFACTURER, " Audiora "));
    }

    @Test
    void addRejectsBlankTooLongOrTakenName() throws SQLException {
        when(dictionaries.existsByName(any(), eq(DictionaryType.CATEGORY), eq("Małe AGD"), eq(0L))).thenReturn(true);

        assertThrows(ValidationException.class, () -> dictionaryService.add(DictionaryType.CATEGORY, " "));
        assertThrows(ValidationException.class, () -> dictionaryService.add(DictionaryType.CATEGORY, "x".repeat(101)));
        assertThrows(ValidationException.class, () -> dictionaryService.add(DictionaryType.CATEGORY, "Małe AGD"));
        verify(dictionaries, never()).insert(any(), any(), any());
    }

    @Test
    void renameKeepsActivityAndRejectsNameOfAnotherItem() throws SQLException {
        when(dictionaries.existsByName(any(), eq(DictionaryType.CATEGORY), eq("Małe AGD"), eq(4L))).thenReturn(true);

        assertEquals(new DictionaryItem(4, "Duże AGD do zabudowy", false),
                dictionaryService.rename(DictionaryType.CATEGORY, 4, "Duże AGD do zabudowy"));
        verify(dictionaries).updateName(any(), eq(DictionaryType.CATEGORY), eq(4L), eq("Duże AGD do zabudowy"));
        assertThrows(ValidationException.class, () -> dictionaryService.rename(DictionaryType.CATEGORY, 4, "Małe AGD"));
    }

    @Test
    void setActiveReactivatesItem() throws SQLException {
        assertEquals(new DictionaryItem(4, "Duże AGD", true),
                dictionaryService.setActive(DictionaryType.CATEGORY, 4, true));
        verify(dictionaries).updateActive(any(), eq(DictionaryType.CATEGORY), eq(4L), eq(true));
    }
}
