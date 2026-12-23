.PHONY: up down restart build logs ps test apk apk-debug clean-apk

APK_OUT := android/app/build/outputs/apk/release/app-release.apk
APK_NAMED := dist/WillemPadgids-v1.0.0.apk

up:
	docker compose up -d --build

down:
	docker compose down

restart:
	docker compose restart

build:
	docker compose build

logs:
	docker compose logs -f

ps:
	docker compose ps

test:
	docker compose exec -T backend python -m pytest -v

apk:
	mkdir -p dist
	docker run --rm \
		-v $(CURDIR)/android:/workspace \
		-v willem_padgids_gradle_cache:/root/.gradle \
		-w /workspace \
		ghcr.io/cirruslabs/android-sdk:36 \
		bash -c "chmod +x gradlew && ./gradlew assembleRelease --no-daemon"
	cp $(APK_OUT) $(APK_NAMED)
	@echo "Built signed release APK: $(APK_NAMED)"

apk-debug:
	docker run --rm \
		-v $(CURDIR)/android:/workspace \
		-v willem_padgids_gradle_cache:/root/.gradle \
		-w /workspace \
		ghcr.io/cirruslabs/android-sdk:36 \
		bash -c "chmod +x gradlew && ./gradlew assembleDebug --no-daemon"

clean-apk:
	docker run --rm \
		-v $(CURDIR)/android:/workspace \
		-v willem_padgids_gradle_cache:/root/.gradle \
		-w /workspace \
		ghcr.io/cirruslabs/android-sdk:36 \
		bash -c "chmod +x gradlew && ./gradlew clean --no-daemon"
