// SPDX-License-Identifier: MIT
// Private USB/BLE-only profile. Arduino pin numbers equal Nordic GPIO numbers.
// This is NOT the Pro Micro header pin order.
#pragma once
#define VARIANT_MCK (64000000ul)
#define USE_LFXO
#include "WVariant.h"
#define PINS_COUNT 48
#define NUM_DIGITAL_PINS 48
#define NUM_ANALOG_INPUTS 6
#define NUM_ANALOG_OUTPUTS 0
#define PIN_LED1 15
#define PIN_LED2 15
#define LED_BUILTIN PIN_LED1
#define LED_CONN PIN_LED2
#define LED_RED PIN_LED1
#define LED_BLUE PIN_LED2
#define LED_STATE_ON 0
#define PIN_A0 2
#define PIN_A1 3
#define PIN_A2 4
#define PIN_A3 5
#define PIN_A4 28
#define PIN_A5 29
#define ADC_RESOLUTION 14
#define PIN_AREF 31
#define PIN_SERIAL1_RX 8
#define PIN_SERIAL1_TX 6
#define SPI_INTERFACES_COUNT 1
#define PIN_SPI_MISO 31
#define PIN_SPI_MOSI 29
#define PIN_SPI_SCK 30
#define WIRE_INTERFACES_COUNT 1
#define PIN_WIRE_SDA 17
#define PIN_WIRE_SCL 20
static const uint8_t A0=PIN_A0, A1=PIN_A1, A2=PIN_A2, A3=PIN_A3, A4=PIN_A4, A5=PIN_A5;
static const uint8_t SS=2, MOSI=PIN_SPI_MOSI, MISO=PIN_SPI_MISO, SCK=PIN_SPI_SCK;
