package blackjack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;

class PlayerHumanTest {

  BufferedReader input = mock(BufferedReader.class);

  String captureOutput(Runnable action) {
    PrintStream previous = System.out;
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
    try {
      action.run();
    } finally {
      System.setOut(previous);
    }
    return output.toString(StandardCharsets.UTF_8);
  }

  List<String> outputBeforeEachRead(List<String> lines, Consumer<BufferedReader> action) {
    PrintStream previous = System.out;
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    List<String> snapshots = new java.util.ArrayList<>();
    BufferedReader reader =
        new BufferedReader(java.io.Reader.nullReader()) {
          int index;

          @Override
          public String readLine() {
            snapshots.add(output.toString(StandardCharsets.UTF_8));
            return lines.get(index++);
          }
        };
    System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
    try {
      action.accept(reader);
    } finally {
      System.setOut(previous);
    }
    return snapshots;
  }

  @ParameterizedTest
  @CsvSource({"q,true", "Q,true", "'',false"})
  void quitCommands(String line, boolean expected) throws Exception {
    when(input.readLine()).thenReturn(line);
    assertEquals(expected, new PlayerHuman(100, 1, input).decideIfQuit());
  }

  @Test
  void retriesInvalidQuit() throws Exception {
    when(input.readLine()).thenReturn("wrong", "q");
    assertTrue(new PlayerHuman(100, 1, input).decideIfQuit());
  }

  @Test
  void explainsInvalidQuitBeforeRequestingAnotherCommand() {
    List<String> output =
        outputBeforeEachRead(
            List.of("wrong", ""),
            reader -> assertFalse(new PlayerHuman(100, 1, reader).decideIfQuit()));
    assertTrue(output.get(0).contains("Your account is 100."));
    assertTrue(output.get(1).contains("Your command is incorrect."));
  }

  @Test
  void exactMinimumBalanceStillOffersQuitChoice() throws Exception {
    when(input.readLine()).thenReturn("");
    assertFalse(new PlayerHuman(1, 1, input).decideIfQuit());
    verify(input).readLine();
  }

  @Test
  void brokePlayerQuits() {
    assertTrue(new PlayerHuman(0, 1, input).decideIfQuit());
  }

  @Test
  void quitReadFailure() throws Exception {
    when(input.readLine()).thenThrow(new IOException("test"));
    assertThrows(RuntimeException.class, () -> new PlayerHuman(100, 1, input).decideIfQuit());
  }

  @ParameterizedTest
  @CsvSource({"'',1", "1,1", "99,99", "100,100"})
  void validBet(String line, int amount) throws Exception {
    when(input.readLine()).thenReturn(line);
    IBanker b = mock(IBanker.class);
    PlayerHuman p = new PlayerHuman(100, 1, input);
    p.bet(b);
    verify(b).placeBet(p, p.getHand(), amount);
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "-1", "101", "abc", "2147483648"})
  void invalidBetIsRetried(String invalid) throws Exception {
    when(input.readLine()).thenReturn(invalid, "5");
    IBanker b = mock(IBanker.class);
    PlayerHuman p = new PlayerHuman(100, 1, input);
    p.bet(b);
    verify(b).placeBet(p, p.getHand(), 5);
  }

  @Test
  void explainsInvalidBetBeforeRequestingAnotherAmount() {
    List<String> output =
        outputBeforeEachRead(
            List.of("wrong", "5"),
            reader -> new PlayerHuman(100, 1, reader).bet(mock(IBanker.class)));
    assertTrue(output.get(0).contains("Type how much do you want to bet."));
    assertTrue(output.get(1).contains("Your bet is incorrect."));
  }

  @Test
  void exactMinimumDoesNotPrompt() {
    PlayerHuman p = new PlayerHuman(1, 1, input);
    p.bet(mock(IBanker.class));
    verifyNoInteractions(input);
  }

  @Test
  void betReadFailure() throws Exception {
    when(input.readLine()).thenThrow(new IOException("test"));
    assertThrows(
        RuntimeException.class, () -> new PlayerHuman(100, 1, input).bet(mock(IBanker.class)));
  }

  @Test
  void initialSplitCount() {
    assertEquals(0, new PlayerHuman(100, 1, input).countSplitHands());
  }

  @Test
  void splitCountAdvancesWithAllocatedHands() {
    PlayerHuman p = new PlayerHuman(100, 1, input);
    p.nextHand();
    assertEquals(1, p.countSplitHands());
  }

  @Test
  void allocatesThreeDistinctHands() {
    PlayerHuman p = new PlayerHuman(100, 1, input);
    assertEquals(3, Set.of(p.nextHand(), p.nextHand(), p.nextHand()).size());
  }

  @Test
  void refusesFourthSplit() {
    PlayerHuman p = new PlayerHuman(100, 1, input);
    p.nextHand();
    p.nextHand();
    p.nextHand();
    assertNull(p.nextHand());
  }

  @Test
  void resetReleasesSplitSlots() {
    PlayerHuman p = new PlayerHuman(100, 1, input);
    p.nextHand();
    p.nextHand();
    p.returnAllCards();
    assertEquals(0, p.countSplitHands());
  }

  @Test
  void resetClearsEachOccupiedHand() {
    try (MockedConstruction<Hand> hands =
        mockConstruction(Hand.class, (h, c) -> when(h.countElements()).thenReturn(1))) {
      PlayerHuman p = new PlayerHuman(100, 1, input);
      p.returnAllCards();
      verify(hands.constructed().get(3)).clear();
    }
  }

  @Test
  void resetRestoresEveryHandAndSkipsEmptyHandClearing() {
    try (MockedConstruction<Hand> hands = mockConstruction(Hand.class)) {
      PlayerHuman p = new PlayerHuman(100, 1, input);
      p.returnAllCards();

      for (Hand hand : hands.constructed()) {
        verify(hand).setAllowedHit(true);
        verify(hand).setAllowedSplit(true);
        verify(hand).setAllowedDouble(true);
        verify(hand).setAllowedSurrender(true);
        verify(hand).setSurrendered(false);
        verify(hand, never()).clear();
      }
    }
  }

  @Test
  void resetReturnsCardsCollectedFromOccupiedHands() {
    ICard card = mock(ICard.class);
    try (MockedConstruction<Hand> hands =
        mockConstruction(
            Hand.class,
            (hand, context) -> {
              when(hand.countElements()).thenReturn(1);
              when(hand.clear()).thenReturn(List.of(card));
            })) {
      Collection<ICard> returned = new PlayerHuman(100, 1, input).returnAllCards();
      assertEquals(4, returned.size());
      assertTrue(returned.stream().allMatch(card::equals));
    }
  }

  @Test
  void playsStandWithMockedAction() throws Exception {
    when(input.readLine()).thenReturn("");
    try (MockedConstruction<Hand> hands = mockConstruction(Hand.class);
        MockedConstruction<ActionStand> actions = mockConstruction(ActionStand.class)) {
      PlayerHuman p = new PlayerHuman(100, 1, input);
      assertEquals(List.of(p.getHand()), p.play(mock(IDealer.class), mock(IBanker.class)));
    }
  }

  @Test
  void playReadFailure() throws Exception {
    when(input.readLine()).thenThrow(new IOException("test"));
    try (MockedConstruction<Hand> hands =
        mockConstruction(Hand.class, (h, c) -> when(h.isAllowedHit()).thenReturn(true))) {
      PlayerHuman p = new PlayerHuman(100, 1, input);
      assertThrows(RuntimeException.class, () -> p.play(mock(IDealer.class), mock(IBanker.class)));
    }
  }

  @Test
  void bustedHandOffersOnlyStand() {
    try (MockedConstruction<Hand> hands =
        mockConstruction(
            Hand.class,
            (hand, context) -> {
              when(hand.isAllowedHit()).thenReturn(true);
              when(hand.isAllowedSplit()).thenReturn(true);
              when(hand.isAllowedDouble()).thenReturn(true);
              when(hand.isAllowedSurrender()).thenReturn(true);
              when(hand.getOptimalValue()).thenReturn(22);
            })) {
      PlayerHuman player = new PlayerHuman(100, 1, input);
      assertEquals(
          List.of(player.getHand()), player.play(mock(IDealer.class), mock(IBanker.class)));
    }
  }

  @Test
  void exactTwentyOneOffersOnlyStand() throws Exception {
    when(input.readLine()).thenReturn("");
    try (MockedConstruction<Hand> hands =
        mockConstruction(
            Hand.class,
            (hand, context) -> {
              when(hand.isAllowedHit()).thenReturn(true);
              when(hand.isAllowedSplit()).thenReturn(true);
              when(hand.isAllowedDouble()).thenReturn(true);
              when(hand.isAllowedSurrender()).thenReturn(true);
              when(hand.getOptimalValue()).thenReturn(21);
              when(hand.getDuplicatedCards()).thenReturn(List.of(mock(ICard.class)));
            })) {
      PlayerHuman player = new PlayerHuman(100, 1, input);
      assertEquals(
          List.of(player.getHand()), player.play(mock(IDealer.class), mock(IBanker.class)));
      verifyNoInteractions(input);
    }
  }

  @Test
  void unaffordableActionsOfferOnlyStand() {
    IBanker banker = mock(IBanker.class);
    when(banker.getBet(any(Hand.class))).thenReturn(2);
    try (MockedConstruction<Hand> hands =
        mockConstruction(
            Hand.class,
            (hand, context) -> {
              when(hand.isAllowedSplit()).thenReturn(true);
              when(hand.isAllowedDouble()).thenReturn(true);
              when(hand.getOptimalValue()).thenReturn(20);
            })) {
      PlayerHuman player = new PlayerHuman(1, 1, input);
      assertEquals(List.of(player.getHand()), player.play(mock(IDealer.class), banker));
    }
  }

  @Test
  void splitLimitOffersOnlyStand() {
    try (MockedConstruction<Hand> hands =
        mockConstruction(
            Hand.class,
            (hand, context) -> {
              when(hand.isAllowedSplit()).thenReturn(true);
              when(hand.getOptimalValue()).thenReturn(20);
            })) {
      PlayerHuman player = new PlayerHuman(100, 1, input);
      player.nextHand();
      player.nextHand();
      player.nextHand();
      assertEquals(
          List.of(player.getHand()), player.play(mock(IDealer.class), mock(IBanker.class)));
    }
  }

  @Test
  void exactSplitLimitDoesNotOfferAnotherSplit() throws Exception {
    when(input.readLine()).thenReturn("");
    try (MockedConstruction<Hand> hands =
        mockConstruction(
            Hand.class,
            (hand, context) -> {
              when(hand.isAllowedSplit()).thenReturn(true);
              when(hand.getOptimalValue()).thenReturn(20);
              when(hand.getDuplicatedCards()).thenReturn(List.of(mock(ICard.class)));
            })) {
      PlayerHuman player = new PlayerHuman(100, 1, input);
      player.nextHand();
      player.nextHand();
      player.nextHand();
      assertEquals(
          List.of(player.getHand()), player.play(mock(IDealer.class), mock(IBanker.class)));
      verifyNoInteractions(input);
    }
  }

  @Test
  void exactFundsPermitSplit() throws Exception {
    ICard duplicate = mock(ICard.class);
    IBanker banker = mock(IBanker.class);
    when(input.readLine()).thenReturn("1");
    when(banker.getBet(any(Hand.class))).thenReturn(10);
    try (MockedConstruction<Hand> hands =
            mockConstruction(
                Hand.class,
                (hand, context) -> {
                  when(hand.isAllowedSplit()).thenReturn(true);
                  when(hand.getOptimalValue()).thenReturn(20);
                  when(hand.getDuplicatedCards()).thenReturn(List.of(duplicate));
                });
        MockedConstruction<ActionSplit> actions =
            mockConstruction(
                ActionSplit.class,
                (action, context) -> when(action.execute()).thenReturn(List.of()))) {
      new PlayerHuman(10, 1, input).play(mock(IDealer.class), banker);
      verify(input).readLine();
      verify(actions.constructed().get(0)).execute();
    }
  }

  @Test
  void exactFundsPermitDouble() throws Exception {
    IBanker banker = mock(IBanker.class);
    when(input.readLine()).thenReturn("1");
    when(banker.getBet(any(Hand.class))).thenReturn(10);
    try (MockedConstruction<Hand> hands =
            mockConstruction(
                Hand.class,
                (hand, context) -> {
                  when(hand.isAllowedDouble()).thenReturn(true);
                  when(hand.getOptimalValue()).thenReturn(20);
                });
        MockedConstruction<ActionDouble> actions =
            mockConstruction(
                ActionDouble.class,
                (action, context) -> when(action.execute()).thenReturn(List.of()))) {
      new PlayerHuman(10, 1, input).play(mock(IDealer.class), banker);
      verify(input).readLine();
      verify(actions.constructed().get(0)).execute();
    }
  }

  @Test
  void splitCanBeFirstOfferedAction() throws Exception {
    ICard duplicate = mock(ICard.class);
    when(input.readLine()).thenReturn("1");
    try (MockedConstruction<Hand> hands =
        mockConstruction(
            Hand.class,
            (hand, context) -> {
              when(hand.isAllowedSplit()).thenReturn(true);
              when(hand.getOptimalValue()).thenReturn(20);
              when(hand.getDuplicatedCards()).thenReturn(List.of(duplicate));
            });
        MockedConstruction<ActionSplit> actions =
            mockConstruction(
                ActionSplit.class,
                (action, context) -> when(action.execute()).thenReturn(List.of()))) {
      PlayerHuman player = new PlayerHuman(100, 1, input);
      String output =
          captureOutput(
              () ->
                  assertEquals(
                      List.of(player.getHand()),
                      player.play(mock(IDealer.class), mock(IBanker.class))));
      assertTrue(output.contains("Type 1 to split"));
    }
  }

  @Test
  void doubleCanBeFirstOfferedAction() throws Exception {
    when(input.readLine()).thenReturn("1");
    try (MockedConstruction<Hand> hands =
        mockConstruction(
            Hand.class,
            (hand, context) -> {
              when(hand.isAllowedDouble()).thenReturn(true);
              when(hand.getOptimalValue()).thenReturn(20);
            })) {
      PlayerHuman player = new PlayerHuman(100, 1, input);
      String output =
          captureOutput(
              () ->
                  assertEquals(
                      List.of(player.getHand()),
                      player.play(mock(IDealer.class), mock(IBanker.class))));
      assertTrue(output.contains("Type 1 to double"));
    }
  }

  @Test
  void surrenderCanBeFirstOfferedAction() throws Exception {
    when(input.readLine()).thenReturn("1");
    try (MockedConstruction<Hand> hands =
        mockConstruction(
            Hand.class,
            (hand, context) -> {
              when(hand.isAllowedSurrender()).thenReturn(true);
              when(hand.getOptimalValue()).thenReturn(20);
            })) {
      PlayerHuman player = new PlayerHuman(100, 1, input);
      String output =
          captureOutput(
              () ->
                  assertEquals(
                      List.of(player.getHand()),
                      player.play(mock(IDealer.class), mock(IBanker.class))));
      assertTrue(output.contains("Type 1 to surrender"));
    }
  }

  @Test
  void playPrintsInitialAndFinalHand() {
    try (MockedConstruction<Hand> hands = mockConstruction(Hand.class)) {
      PlayerHuman player = new PlayerHuman(100, 1, input);
      String output = captureOutput(() -> player.play(mock(IDealer.class), mock(IBanker.class)));
      assertTrue(output.contains("Player's hand:"));
      assertTrue(output.contains("Player's hand finally:"));
    }
  }

  @Test
  void invalidActionExplainsErrorBeforeRetry() {
    try (MockedConstruction<Hand> hands =
        mockConstruction(
            Hand.class,
            (hand, context) -> {
              when(hand.isAllowedHit()).thenReturn(true);
              when(hand.getOptimalValue()).thenReturn(20);
            })) {
      List<String> output =
          outputBeforeEachRead(
              List.of("wrong", ""),
              reader ->
                  new PlayerHuman(100, 1, reader)
                      .play(mock(IDealer.class), mock(IBanker.class)));
      assertTrue(output.get(1).contains("Your selection is incorrect."));
    }
  }
}
