# pokemonOOP

A terminal-based Pokémon battle engine written in Java, designed around
composable battle mechanics and object-oriented architecture.

## Overview

The engine models moves and abilities through a six-interface DSL that
encapsulates behavior in reusable components.

The architecture uses established design patterns to compose battle
mechanics without relying on move-name or ability-name switch statements.

Pokémon, moves, and abilities are loaded from a local JSON snapshot,
allowing battles to run entirely offline.

## Architecture

The engine uses four primary design patterns.

| Pattern | Role |
|---------|------|
| Strategy | Encapsulates interchangeable battle behavior |
| Composite | Combines individual effects into complex mechanics |
| Decorator | Extends existing behavior through composition |
| Command | Represents battle actions as executable operations |

## Core Features

### Composable Battle Mechanics

Moves and abilities are defined through a six-interface OOP DSL.

Behavior is assembled from reusable components, keeping individual
mechanics independent of centralized conditional logic.

### Offline Data

The bundled JSON snapshot includes

| Category | Count |
|----------|------:|
| Pokémon forms | 1,025 |
| Moves | 920 |
| Abilities | 315 |

An optional synchronization command refreshes the local snapshot using
PokéAPI.

### Deterministic Battles

A configurable random seed makes battle outcomes reproducible.

```bash
java -jar target/PokemonOOP-1.0-SNAPSHOT.jar --seed 42
```

This supports repeatable debugging and regression testing.

### Automated Testing

The project includes an offline JUnit 5 test suite.

- 291 tests
- 30 test classes
- No external API dependency during test execution

## Technology Stack

| Technology | Purpose |
|------------|---------|
| Java | Battle engine |
| Maven | Build and dependency management |
| JUnit 5 | Automated testing |
| JSON | Local battle data |
| Maven Shade | Standalone JAR packaging |

## Getting Started

### Prerequisites

- Java 27
- Maven

### Compile

```bash
mvn -q compile
```

### Run Tests

```bash
mvn test
```

### Build

```bash
mvn -q clean package
```

The build produces a self-contained JAR in the `target` directory.

## Usage

### Interactive Battle

```bash
java -jar target/PokemonOOP-1.0-SNAPSHOT.jar
```

### Seeded Battle

```bash
java -jar target/PokemonOOP-1.0-SNAPSHOT.jar --seed 42
```

### Refresh Local Data

```bash
java -jar target/PokemonOOP-1.0-SNAPSHOT.jar --sync-pokeapi
```

## Engineering Focus

- Object-oriented modeling of complex game mechanics
- Reusable behavior through composition
- Separation of battle rules and action execution
- Reproducible simulation through seeded randomness
- Offline execution and automated testing
