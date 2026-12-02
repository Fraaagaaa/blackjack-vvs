package blackjack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class HandConstructorDefectTest {

  static class ConstructorDispatchProbe extends Hand {
    int setterCalls;

    ConstructorDispatchProbe() {
      super(null, 0, true);
    }

    @Override
    public void setAllowedHit(boolean allowed) {
      setterCalls++;
    }

    @Override
    public void setAllowedSplit(boolean allowed) {
      setterCalls++;
    }

    @Override
    public void setAllowedDouble(boolean allowed) {
      setterCalls++;
    }

    @Override
    public void setAllowedSurrender(boolean allowed) {
      setterCalls++;
    }
  }

  @Test
  @Tag("known-bug")
  void BUG006_constructorMustNotDispatchToOverridableSetters() {
    assertEquals(0, new ConstructorDispatchProbe().setterCalls);
  }
}
