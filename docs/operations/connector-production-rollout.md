# FINEMP Connector — rollout de homologação no cliente

## Escopo

Este runbook prepara a **homologação operacional** do FINEMP Connector em uma máquina que alcança o Questor/Firebird localmente.

Ele não declara o Connector homologado apenas porque o CI ficou verde.

### VALIDADO EM CI

O Backend CI valida que:

- o projeto compila e os testes automatizados passam;
- o JAR standalone do Connector é produzido;
- `java -jar ...-connector.jar --help` executa sem iniciar API, JPA, Flyway ou PostgreSQL;
- em merge verde para `main`, o CI gera um SHA-256 e publica um artifact temporário de homologação.

### AINDA EXIGE HOMOLOGAÇÃO NO CLIENTE

- Firebird/Questor real;
- usuário Firebird somente leitura;
- mapeamento real da identidade da Company;
- acesso de rede local ao Firebird;
- saída HTTPS da máquina para o FINEMP;
- primeiro ciclo claim → heartbeat → snapshot → complete → receipt;
- conferência de contagens e ausência de duplicação;
- start/stop/restart no ambiente operacional escolhido.

## 1. Pré-requisitos

Na máquina do cliente:

- Java 21 disponível para a conta operacional;
- acesso local/rede privada ao Firebird;
- usuário Firebird dedicado e **somente leitura**;
- saída HTTPS permitida apenas para a origem FINEMP esperada;
- diretório local protegido para o Connector;
- conta de serviço definida pelo operador.

Nunca abrir a porta Firebird 3050 para a internet.

## 2. Obter o artifact

Após merge verde na `main`:

1. abrir a execução **Backend CI** correspondente ao commit;
2. baixar o artifact `finemp-connector-<commit>`;
3. extrair em diretório operacional protegido.

O pacote contém:

- `finemp-api-0.0.1-SNAPSHOT-connector.jar`;
- `finemp-api-0.0.1-SNAPSHOT-connector.jar.sha256`;
- `connector.properties.example`;
- documentação operacional;
- `windows/connector-windows-install.ps1`;
- `windows/connector-windows-run.ps1`;
- `windows/connector-windows-control.ps1`;
- `windows/connector-windows-update.ps1`.

O artifact é de homologação e possui retenção limitada. Ele não é uma release pública definitiva.

## 3. Verificar integridade

Linux:

```bash
sha256sum -c finemp-api-0.0.1-SNAPSHOT-connector.jar.sha256
```

PowerShell:

```powershell
$expected = (Get-Content .\finemp-api-0.0.1-SNAPSHOT-connector.jar.sha256).Split()[0].ToLower()
$actual = (Get-FileHash .\finemp-api-0.0.1-SNAPSHOT-connector.jar -Algorithm SHA256).Hash.ToLower()
if ($actual -ne $expected) { throw "Checksum do FINEMP Connector inválido." }
```

Checksum confirma integridade do arquivo obtido. Não substitui uma política futura de assinatura de código.

## 4. Preparar configuração local

Copiar `connector.properties.example` para um arquivo local fora do repositório.

Codificação do arquivo:

- UTF-8 **sem BOM** é o formato padrão. Copiar o exemplo com `Copy-Item` preserva esse formato, e o Bloco de Notas atual grava UTF-8 sem BOM.
- UTF-8 **com BOM** também é aceito. É o formato de `Set-Content -Encoding UTF8` no Windows PowerShell 5.1. Um único BOM no início é ignorado e nunca vira parte da primeira chave (#430).
- UTF-16 é recusado com erro de configuração. É o padrão de `Out-File` e do redirecionamento `>` no Windows PowerShell 5.1. Salve novamente como UTF-8.

O arquivo contém **referências** aos secrets, não seus valores.

Configurar somente valores previamente homologados:

- `source-id`;
- origem HTTPS do FINEMP;
- nomes das referências de ambiente;
- mapeamento real da identidade Questor, incluindo estabelecimento fiscal quando a tabela não for 1:1 por empresa;
- limites operacionais validados.

Não colocar no properties:

- token;
- senha Firebird;
- usuário Firebird;
- JDBC URL com credencial;
- CNPJ ou dados reais em documentação pública.

Os valores secretos devem ser disponibilizados no ambiente seguro da conta de serviço usando os nomes referenciados pelo properties.

## 5. Validar configuração sem conectar

Executar:

```text
java -jar finemp-api-0.0.1-SNAPSHOT-connector.jar --validate connector.properties
```

Resultado esperado:

```text
Configuração local válida. Conexões e permissões externas não foram testadas.
```

Este passo **não** prova acesso ao Firebird nem ao FINEMP.

## 6. Primeiro run controlado

Antes do primeiro run:

- credencial machine da AccountingSource já provisionada no FINEMP;
- Company/AccountingSource corretas confirmadas;
- Firebird read-only testado pelo operador;
- identidade Questor real mapeada e conferida;
- janela de homologação combinada.

Executar em foreground:

```text
java -jar finemp-api-0.0.1-SNAPSHOT-connector.jar --run connector.properties
```

Não habilitar debug HTTP/JDBC que possa imprimir headers ou propriedades sensíveis.

## 7. Evidências do smoke

Confirmar sem copiar dados reais para Issue/chat:

- perfil iniciou sem expor secrets;
- Connector alcançou somente a origem HTTPS esperada;
- claim foi obtido;
- heartbeat permaneceu vigente;
- identidade observada correspondeu à Company esperada;
- sessão Firebird permaneceu read-only;
- snapshot foi publicado;
- complete/receipt concluíram;
- contagens conferem com o escopo controlado;
- reexecução não duplicou movimentos;
- falha controlada não corrompeu estado;
- logs permanecem sanitizados.

Registrar na #310 somente o resultado sanitizado.

## 8. Stop e restart durante homologação

No primeiro smoke, o processo deve permanecer em foreground para que stop/restart sejam observáveis.

Stop:

- enviar interrupção normal ao processo;
- aguardar encerramento;
- confirmar que o lock local foi liberado pelo processo/SO.

Restart:

- iniciar novamente com o mesmo properties protegido;
- confirmar novo claim vigente;
- verificar que fencing/idempotência impedem reaproveitamento indevido de tentativa antiga.

## 9. Runtime automático no Windows

### DECISÃO

A primeira instalação permanente suportada usa o **Agendador de Tarefas do Windows**. O Connector continua sendo o mesmo JAR Java 21; não é registrado com `sc.exe`, porque uma JVM comum não implementa o protocolo do Windows Service Control Manager. Também não é adicionado wrapper executável de terceiros nesta fase.

O task:
- dispara em `AtStartup`;
- roda sob a mesma conta Windows que executou o instalador;
- pode executar mesmo sem sessão interativa;
- usa Java 21 por caminho explícito, sem alterar o Java 8/PATH/JAVA_HOME do Questor;
- ignora segunda instância do próprio task e o Connector mantém o lock por AccountingSource;
- reinicia após saída com falha conforme política do Task Scheduler;
- inicia o bootstrap com `-ExecutionPolicy Bypass` apenas no processo PowerShell do task, sem alterar a política persistente da máquina.

### Secrets locais

Nesta distribuição Windows, o `connector.properties` deve usar a forma canônica `chave=valor` em todas as entradas; variantes aceitas por `java.util.Properties`, como `chave:valor`, são rejeitadas pelo instalador para que a descoberta de referências de secret seja determinística.

Os valores referenciados por `*-env` no `connector.properties` precisam existir apenas no ambiente do processo que executa o instalador. O instalador os converte para `SecureString` e grava `connector-secrets.clixml`.

No Windows, `Export-Clixml` protege `SecureString` com DPAPI da conta atual. Por isso:
- execute o instalador **logado como a conta operacional que executará o Connector**;
- outra conta Windows não deve conseguir reaproveitar o arquivo;
- o arquivo recebe ACL restrita à conta operacional e SYSTEM;
- o task não recebe token, senha ou JDBC em argumentos;
- o bootstrap recupera os secrets somente para o ambiente do processo Java.

O ambiente local continua não sendo declarado cofre definitivo; a política de vault pode evoluir sem alterar o protocolo Connector.

### Instalação

Em PowerShell elevado, com as variáveis `FINEMP_CONNECTOR_*` já carregadas na sessão e sem exibir seus valores:

```powershell
.\windows\connector-windows-install.ps1 `
  -JavaExePath "C:\caminho\java21\bin\java.exe" `
  -ConnectorJarPath "C:\caminho\finemp-api-0.0.1-SNAPSHOT-connector.jar" `
  -ConfigPath "C:\caminho\connector.properties"
```

O instalador:
1. confirma Windows e Java 21;
2. executa `--validate` **antes de interromper um runtime já instalado**;
3. se o task já existir, interrompe a execução atual e confirma que ela encerrou;
4. copia o JAR validado, o `connector.properties` e os scripts de runtime para `C:\ProgramData\FINEMP\Connector`;
5. aplica ACL explícita à conta operacional, SYSTEM e ao grupo Administradores pelo SID conhecido do Windows;
6. sela as referências de ambiente por DPAPI;
7. registra/atualiza o task `FINEMP Connector` em `AtStartup`;
8. inicia o task.

O task referencia somente as cópias protegidas em `ProgramData`; depois de uma instalação validada ele não depende de Downloads, Desktop, pasta temporária ou do local onde o artifact foi extraído.

A senha solicitada é a senha da conta Windows atual para o Task Scheduler armazenar a credencial de logon; ela não é escrita em arquivo nem passada para o Java.

O `ExecutionPolicy Bypass` é aplicado somente ao processo do task para que ambientes com política persistente `Restricted` não impeçam o bootstrap após reboot. Isso não altera `LocalMachine`, `CurrentUser` ou a política corporativa persistente.

### Instalação guiada pelo Connector Manager

Quando o Manager mostrar **Não instalado**, o botão **Instalar runtime** pode ser usado como fachada segura sobre o mesmo instalador oficial.

Fluxo:
1. selecionar o `java.exe` do Java 21;
2. selecionar o Connector JAR da distribuição homologada;
3. selecionar o `connector.properties`;
4. o Manager valida localmente os três caminhos;
5. confirma Java 21;
6. executa o Connector com `--validate` antes da elevação;
7. somente depois abre um PowerShell elevado via UAC e delega ao `connector-windows-install.ps1`;
8. a senha da conta Windows é pedida **pelo próprio PowerShell elevado**, não pelo Manager;
9. ao final, o Manager relê o estado real do runtime.

O Manager não transporta token, JDBC URL, login ou senha nos argumentos da instalação. Os `FINEMP_CONNECTOR_*` continuam seguindo o contrato existente de ambiente de processo → DPAPI. Se eles não estiverem disponíveis para validar a configuração, a instalação é bloqueada antes do UAC.

O wizard não oferece reinstalação destrutiva quando já existe runtime. Quando o runtime está instalado e o estado pode ser consultado, o Manager oferece **Atualizar runtime** para trocar o JAR e os scripts de execução/controle da mesma distribuição como uma unidade. Configuração, cofre DPAPI, runtime JSON e logs são preservados. Credenciais continuam seguindo a seção **Rotação de credencial ou atualização de configuração** abaixo.

Se a primeira instalação for cancelada ou falhar antes de registrar/iniciar o Task Scheduler, o Manager mostra **Instalação incompleta**. Esse estado oferece o mesmo botão **Instalar runtime** para repetir o fluxo com segurança; um runtime concluído ou legado não é tratado como incompleto apenas por não possuir marcadores novos.

### Controle

```powershell
C:\ProgramData\FINEMP\Connector\connector-windows-control.ps1 -Action Status
C:\ProgramData\FINEMP\Connector\connector-windows-control.ps1 -Action Start
C:\ProgramData\FINEMP\Connector\connector-windows-control.ps1 -Action Stop
C:\ProgramData\FINEMP\Connector\connector-windows-control.ps1 -Action Restart
```

Uninstall remove apenas o task e preserva JAR, configuração runtime, secrets DPAPI e logs para rollback/auditoria:

```powershell
C:\ProgramData\FINEMP\Connector\connector-windows-control.ps1 -Action Uninstall
```

### Atualização do runtime (JAR + scripts da distribuição)

Para um runtime já instalado, quando **Java, connector.properties e secrets não mudaram**, prefira o Manager. O JAR selecionado deve estar na mesma distribuição do Manager aberto, porque o updater aplica junto os scripts Windows compatíveis:

1. baixe/extrate o artifact homologado da `main`;
2. mantenha o JAR e seu `.sha256` lado a lado;
3. abra o Connector Manager e confirme o estado atual;
4. clique **Atualizar runtime** e selecione o novo Connector JAR;
5. o updater lê Java/config/secrets DPAPI do runtime instalado, valida o novo JAR antes de parar o task e, quando aplicável, valida o SHA-256;
6. com o task parado, faz backup e substitui em conjunto o JAR, `connector-windows-run.ps1` e `connector-windows-control.ps1`;
7. se o runtime estava em execução, ele precisa voltar a `Running`; se a troca/start falhar, os três arquivos anteriores são restaurados;
8. `connector.properties`, cofre DPAPI, runtime JSON e logs não são substituídos.
7. confira novamente **Status** e **Validar configuração**.

O fluxo não recebe token, senha, JDBC URL ou `FINEMP_CONNECTOR_*` em argumentos e não regrava `connector.properties` nem `connector-secrets.clixml`.

### Rotação de credencial ou atualização de configuração

Quando **configuração ou secrets mudarem**, use o instalador completo:

1. carregar os novos valores `FINEMP_CONNECTOR_*` somente na sessão PowerShell atual;
2. manter um JAR/configuração de origem já verificados;
3. executar novamente `connector-windows-install.ps1` com os novos caminhos;
4. o instalador valida a nova configuração antes de parar a execução instalada;
5. após a validação, substitui as cópias protegidas e atualiza o task.

Nunca editar `connector-secrets.clixml` nem inserir segredo no `connector.properties`.

### Homologação obrigatória no Windows real

Antes de marcar este mecanismo como aceito:
- `Status` deve mostrar task em execução;
- stop precisa encerrar o Connector e liberar o lock;
- start/restart precisam recuperar polling;
- logout do usuário não pode interromper o Connector;
- reboot precisa iniciar o Connector sem login interativo;
- falha do processo deve ser observável em `LastTaskResult`/log e reiniciada pela política;
- Java 8 do Questor deve permanecer inalterado;
- secrets não podem aparecer na linha de comando nem nos logs.

## 10. Aceite físico final do runtime Windows

Esta etapa fecha os gates operacionais restantes da #310. Execute somente na máquina já instalada e homologada, com o runtime apontando para a fonte correta.

### 10.1 Baseline antes dos testes

Em PowerShell elevado:

```powershell
$control = "C:\ProgramData\FINEMP\Connector\connector-windows-control.ps1"
& $control -Action Status

$runtime = Get-Content "C:\ProgramData\FINEMP\Connector\connector-windows-runtime.json" -Raw -Encoding UTF8 | ConvertFrom-Json
& $runtime.javaExePath -version
```

Aceite:

- task `FINEMP Connector` está `Running`;
- o Java do runtime é 21;
- o Java padrão do Questor/Windows não foi alterado;
- nenhuma linha de comando ou saída contém segredo.

### 10.2 Logoff/login sem interromper o runtime

Objetivo: provar que o Connector não depende da sessão interativa.

1. Com o task em `Running`, faça logoff da conta operacional.
2. Em outro dispositivo/sessão, sem entrar novamente na máquina, crie pelo FINEMP uma SyncRun controlada para um período já homologado.
3. Ainda com a conta operacional deslogada, aguarde a SyncRun atingir estado terminal no FINEMP e confirme que ela foi processada com sucesso/idempotência.
4. Só depois entre novamente no Windows e confira:

```powershell
$control = "C:\\ProgramData\\FINEMP\\Connector\\connector-windows-control.ps1"
& $control -Action Status
```

5. Confira no FINEMP o resultado da SyncRun.

PASS quando:

- o task permaneceu operacional sem sessão interativa;
- a SyncRun foi processada pelo runtime instalado;
- a reexecução é idempotente;
- não houve intervenção manual no JAR.

Se não houver outro dispositivo/sessão para criar **e acompanhar até a conclusão** a SyncRun enquanto a conta está deslogada, registre o gate como **não executado**; não substitua por inferência.

### 10.3 Reboot/startup automático antes do login

Objetivo: provar o trigger `AtStartup`.

Antes do reboot, salve qualquer trabalho aberto. Reinicie a máquina pelo procedimento operacional normal.

Após o Windows voltar, **antes de entrar na conta operacional**, use outro dispositivo/sessão para criar no FINEMP uma SyncRun controlada para um período já homologado. Ainda sem login na máquina operacional, aguarde a SyncRun atingir estado terminal e confirme que ela foi processada. Só então conecte-se à máquina e confira:

```powershell
$control = "C:\\ProgramData\\FINEMP\\Connector\\connector-windows-control.ps1"
& $control -Action Status
Get-ScheduledTask -TaskName "FINEMP Connector" | Select-Object TaskName, State
Get-ScheduledTaskInfo -TaskName "FINEMP Connector" | Select-Object LastRunTime, LastTaskResult
```

PASS quando:

- o task iniciou pelo `AtStartup` sem login interativo;
- a SyncRun foi processada;
- o Connector continuou usando o Java 21 explícito;
- o Java 8 padrão do Questor permaneceu intacto.

### 10.4 Falha controlada de saída HTTPS e recuperação

Objetivo: provar que uma indisponibilidade de rede não exige reinstalação e não produz duplicação.

**DECISÃO:** bloquear somente o tráfego TCP/443 do executável Java 21 usado pelo Connector. Não desabilitar a placa de rede, não alterar DNS do cliente e não bloquear a porta/conexão Firebird/Questor.

Primeiro capture o caminho do Java a partir do runtime instalado:

```powershell
$runtime = Get-Content "C:\ProgramData\FINEMP\Connector\connector-windows-runtime.json" -Raw -Encoding UTF8 | ConvertFrom-Json
$java = $runtime.javaExePath
```

Crie uma regra temporária de firewall:

```powershell
$ruleName = "FINEMP Connector homologacao - bloqueio temporario"
New-NetFirewallRule -DisplayName $ruleName -Direction Outbound -Program $java -Protocol TCP -RemotePort 443 -Action Block
```

Com a regra ativa:

1. confirme que o task continua `Running`;
2. crie no FINEMP uma SyncRun controlada;
3. confirme que ela não é concluída enquanto a saída HTTPS estiver bloqueada;
4. não altere configuração, secrets ou banco.

Remova **sempre** a regra temporária:

```powershell
Remove-NetFirewallRule -DisplayName $ruleName
```

Depois da remoção:

1. confirme que o Connector recupera o polling sem reinstalação;
2. confira que a SyncRun é processada/reprocessada conforme o protocolo;
3. repita um período já conhecido e confirme idempotência;
4. confira os logs sanitizados em:

```powershell
$runtime.logDirectory
```

PASS quando:

- o Connector recupera comunicação após a regra ser removida;
- não há duplicação;
- nenhum secret aparece nos logs;
- não foi necessário editar `connector.properties`, DPAPI ou Task Scheduler.

Se a política corporativa não permitir criar regra local de firewall, **não contorne a política**: registre este gate como pendente e use um procedimento de indisponibilidade aprovado pela TI do cliente.

### 10.5 Registro sanitizado na #310

Registrar somente:

- `logoff/login: PASS|FAIL|NÃO EXECUTADO`;
- `reboot/startup: PASS|FAIL|NÃO EXECUTADO`;
- `falha de rede/recuperação: PASS|FAIL|NÃO EXECUTADO`;
- resultado sanitizado da SyncRun (status e contagens);
- `Java padrão Questor intacto: PASS|FAIL`;
- `Connector Java 21 explícito: PASS|FAIL`;
- `logs sanitizados: PASS|FAIL`.

Nunca registrar senha Windows, segredo do Connector, credencial Firebird, CNPJ, razão social, histórico ou valores contábeis.

## 11. Critério para chamar de homologado

Somente marcar o Connector como homologado quando os itens da #310 forem executados no ambiente real e a evidência sanitizada estiver registrada.

Até lá, a formulação correta é:

> Fluxo Questor/Firebird real homologado para leitura e publicação idempotente; runtime automático Windows ainda depende do aceite operacional de start/stop/restart/logout/reboot.
