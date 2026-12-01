# AGENTS.md — Notas do projeto Yomotsu

## Build / execução
- Projeto Android em Kotlin, multi-módulo (Mihon/Anikku fork). Build com Gradle (`./gradlew`).
- `gradle.properties`: build paralelo habilitado (`org.gradle.parallel=true`). `configuration-cache` ainda não foi ativado — testar antes de ligar.
- Sem `python3`/`git` por padrão no sandbox: instalar com `apk add python3 git`.

## Correções aplicadas na branch `yomotsu-improvements`
- `settings.gradle.kts`: `rootProject.name` mudado de `"Mihon"` para `"Yomotsu"` (identidade do build).
- `gradle.properties`: `org.gradle.parallel=true`.
- `i18n/src/commonMain/moko-resources/base/strings.xml`: removida chave duplicada `migrationListScreen.copyNowActionLabel` (linhas 1293–1294).
- `scripts/audit-i18n.py`: ferramenta de auditoria de chaves i18n (duplicatas internas e sobreposição entre módulos).

## Decisões pendentes (do usuário)
- **Licença**: o app é Apache-2.0, mas `dbnet-native` distribui código GPL-3.0 (DBNet/ncnn). Revisar juridicamente a distribuição do APK inteiro.
- **Escopo/foco**: app cobre mangá + novel + anime + Cloud + perfil. Decidir prioridades de manutenção.

## i18n
- 3 módulos: `i18n` (1190 strings), `i18n-aniyomi` (584), `i18n-at` (145) — usam moko-resources (KMP), base em `base/strings.xml`.
- 26 chaves sobrepostas entre `i18n` e `i18n-aniyomi` são esperadas (fork compartilha nomes de chave com valores diferentes) — não é bug.
