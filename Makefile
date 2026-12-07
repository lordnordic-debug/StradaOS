# Atajos para compilar StradaOS desde la terminal, sin Android Studio.
# En Windows usa gradlew.bat directamente (ver docs/BUILD.md).

.PHONY: help sdk build install lint clean play

help:
	@echo "make sdk      Instala el SDK de Android (una sola vez)"
	@echo "make build    Compila el APK de prueba"
	@echo "make install  Compila e instala en el equipo conectado"
	@echo "make lint     Análisis estático"
	@echo "make play     APK de la versión de Google Play"
	@echo "make clean    Borra build/"

sdk:
	./scripts/setup-android-sdk.sh

build:
	./gradlew assembleDebug

install:
	./gradlew installDebug

lint:
	./gradlew lintDebug

play:
	./gradlew assembleRelease -Pplay -Pandroid.useAndroidX=true

clean:
	./gradlew clean
