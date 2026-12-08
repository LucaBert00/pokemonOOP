package com.pokemon.data;

import com.pokemon.api.IMove;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MoveRegistryTest
{
    @Test
    void unknownKeyThrowsIllegalArgumentExceptionWithExactMessage()
    {
        IllegalArgumentException ex = assertThrows(
            IllegalArgumentException.class,
            () -> MoveRegistry.get("not-a-real-move")
        );
        assertEquals("Unknown move: not-a-real-move", ex.getMessage());
    }

    @Test
    void knownKebabCaseKeyResolvesToRegisteredMove()
    {
        IMove tackle = MoveRegistry.get("tackle");
        assertNotNull(tackle);
        assertEquals(0, tackle.priority());
    }

    @Test
    void allRegisteredKeysAreCanonicalKebabCaseSlugs()
    {
        assertEquals(38, MoveRegistry.keys().size());
        for (String key : MoveRegistry.keys())
        {
            assertTrue(key.matches("[a-z0-9]+(-[a-z0-9]+)*"),
                "MoveRegistry key must be lowercase ASCII kebab-case, got: " + key);
        }
    }
}
