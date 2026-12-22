package uk.gov.cabinetoffice.csl.validation.validator;

import jakarta.validation.ConstraintValidatorContext;
import org.apache.commons.beanutils.BeanUtils;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import uk.gov.cabinetoffice.csl.exception.FieldMatchException;
import uk.gov.cabinetoffice.csl.validation.annotation.FieldMatch;

import java.lang.reflect.InvocationTargetException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("no-redis")
public class FieldMatchValidatorTest {

    private final FieldMatchValidator validator = new FieldMatchValidator();

    @Test
    public void shouldReturnTrueIfFieldsMatch() {
        assertTrue(executeValidatorToReturnBoolean("match", "match"));
    }

    @Test
    public void shouldReturnFalseIfFieldsDoNotMatch() {
        assertFalse(executeValidatorToReturnBoolean("match", "no match"));
    }

    @Test
    public void shouldThrowFieldMatchExceptionOnIllegalAccessException() {
        executeValidatorToThrowException(mock(IllegalAccessException.class));
    }

    @Test
    public void shouldThrowFieldMatchExceptionOnNoSuchMethodException() {
        executeValidatorToThrowException(mock(NoSuchMethodException.class));
    }

    @Test
    public void shouldThrowFieldMatchExceptionOnInvocationTargetException() {
        executeValidatorToThrowException(mock(InvocationTargetException.class));
    }

    private boolean executeValidatorToReturnBoolean(String value1, String value2) {
        ConstraintValidatorContext constraintValidatorContext = mock(ConstraintValidatorContext.class);
        FieldMatch fieldMatch = mock(FieldMatch.class);

        when(fieldMatch.first()).thenReturn("first");
        when(fieldMatch.second()).thenReturn("second");

        Object bean = new Object();

        try (MockedStatic<BeanUtils> mockBeanUtils = mockStatic(BeanUtils.class)) {
            mockBeanUtils.when(() -> BeanUtils.getProperty(bean, "first")).thenReturn(value1);
            mockBeanUtils.when(() -> BeanUtils.getProperty(bean, "second")).thenReturn(value2);

            validator.initialize(fieldMatch);
            return validator.isValid(bean, constraintValidatorContext);
        }
    }

    private <T extends Throwable> void executeValidatorToThrowException(T exception) {
        ConstraintValidatorContext constraintValidatorContext = mock(ConstraintValidatorContext.class);
        FieldMatch fieldMatch = mock(FieldMatch.class);

        when(fieldMatch.first()).thenReturn("first");
        when(fieldMatch.second()).thenReturn("second");

        Object bean = new Object();

        try (MockedStatic<BeanUtils> mockBeanUtils = mockStatic(BeanUtils.class)) {
            mockBeanUtils.when(() -> BeanUtils.getProperty(bean, "first")).thenThrow(exception);
            validator.initialize(fieldMatch);

            try {
                validator.isValid(bean, constraintValidatorContext);
                fail("Expected FieldMatchException");
            } catch (FieldMatchException e) {
                assertEquals(exception, e.getCause());
            }
        }
    }
}
