{
  description = "Naxril patches: Reseam Kotlin + Gradle patch bundle for Android apps";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";

  outputs =
    { self, nixpkgs }:
    let
      systems = [
        "x86_64-linux"
        "aarch64-linux"
      ];

      pkgsFor =
        system:
        import nixpkgs {
          inherit system;
          # The Reseam engine is a free download but not a free licence.
          config.allowUnfreePredicate = pkg: nixpkgs.lib.getName pkg == "reseam";
        };

      forEachSystem = f: nixpkgs.lib.genAttrs systems (system: f (pkgsFor system));

      # Keep this in step with the `app.reseam.workspace` plugin version in
      # settings.gradle.kts; the plugin and the CLI are released together.
      reseamVersion = "1.4.0";

      mkReseam =
        pkgs:
        pkgs.stdenv.mkDerivation {
          pname = "reseam";
          version = reseamVersion;

          src = pkgs.fetchurl {
            url = "https://cdn.reseam.app/engine/v${reseamVersion}/reseam-linux-x64";
            hash = "sha256-NH8G5pG+g9H87ITzG5O+ae/sugeHbsfvwdY1sKWPT+U=";
          };

          nativeBuildInputs = [ pkgs.autoPatchelfHook ];
          buildInputs = [
            pkgs.stdenv.cc.cc.lib
            pkgs.libgcc.lib
          ];

          dontUnpack = true;

          installPhase = ''
            install -Dm755 $src $out/bin/reseam
          '';

          meta = {
            description = "Reseam APK patching engine";
            homepage = "https://reseam.app";
            license = pkgs.lib.licenses.unfree;
            mainProgram = "reseam";
            platforms = [ "x86_64-linux" ];
          };
        };
    in
    {
      # `nix run .#reseam -- --version`, and the same binary is on PATH inside
      # `nix develop`. The engine only ships a Linux x64 build.
      packages = nixpkgs.lib.genAttrs [ "x86_64-linux" ] (
        system:
        let
          pkgs = pkgsFor system;
          reseam = mkReseam pkgs;
        in
        {
          inherit reseam;
          default = reseam;
        }
      );

      # `nix develop` (or direnv) gives the toolchain the template expects:
      # Temurin 17 for the Gradle Kotlin toolchain, Node LTS for the release
      # script, Python 3, the Reseam CLI, and the helpers around them.
      #
      # Gradle is not listed on purpose: ./gradlew pins its own distribution.
      # The Android SDK is not listed either: the Reseam Gradle plugin reads
      # ANDROID_HOME, and an SDK installed outside Nix keeps working.
      devShells = forEachSystem (
        pkgs:
        let
          jdk = pkgs.temurin-bin-17;
          reseam = mkReseam pkgs;
          hasReseam = pkgs.stdenv.hostPlatform.isx86_64 && pkgs.stdenv.hostPlatform.isLinux;
        in
        {
          default = pkgs.mkShell {
            packages =
              with pkgs;
              [
                jdk
                nodejs_22
                python3
                git
                gh
                jq
                curl
                unzip
                zip
                android-tools
              ]
              ++ lib.optional hasReseam reseam;

            env.JAVA_HOME = jdk.home;

            shellHook = ''
              echo "Naxril patches dev shell"
              echo "  java:   $(java -version 2>&1 | head -n1)"
              echo "  node:   $(node --version)  npm: $(npm --version)"
              echo "  python: $(python3 --version)"
              if command -v reseam >/dev/null 2>&1; then
                echo "  reseam: $(reseam --version)"
              else
                echo "  reseam: unavailable on this platform (Linux x64 only)"
              fi
              if [ -z "''${ANDROID_HOME:-}" ]; then
                echo
                echo "warning: ANDROID_HOME is not set; point it at an Android SDK with platforms and build-tools."
              else
                echo "  android: $ANDROID_HOME"
              fi
              echo
              echo "Build:  ./gradlew bundle"
              echo "Output: build/reseam/*.reseam"
            '';
          };
        }
      );

      formatter = forEachSystem (pkgs: pkgs.nixfmt);
    };
}
