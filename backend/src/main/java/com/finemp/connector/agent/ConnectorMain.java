package com.finemp.connector.agent;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Separate entry point: deliberately does not call SpringApplication or initialize JPA/HTTP server. */
public final class ConnectorMain {
    private ConnectorMain(){ }
    public static void main(String[] args){int code=execute(args,ConnectorSecretSource.environment(),System.out,System.err);if(code!=0)System.exit(code);}
    static int execute(String[] args,ConnectorSecretSource secrets,PrintStream output,PrintStream error){
        return execute(args,secrets,output,error,ConnectorLocalConnectionProbe::verify);
    }
    static int execute(
            String[] args,
            ConnectorSecretSource secrets,
            PrintStream output,
            PrintStream error,
            BiConsumer<ConnectorLocalConfiguration.Profile,ConnectorSecretSource> connectionProbe) {
        if(args!=null&&args.length==1&&"--help".equals(args[0])){
            output.println("FINEMP Connector: --validate <local-config.properties> | --probe <local-config.properties> <source-id> | --run <local-config.properties>");
            return 0;
        }
        boolean probe=args!=null&&args.length==3&&"--probe".equals(args[0]);
        boolean regular=args!=null&&args.length==2&&("--validate".equals(args[0])||"--run".equals(args[0]));
        if(!probe&&!regular){error.println("FINEMP Connector: argumentos inválidos. Use --help.");return 2;}
        try{
            var config=ConnectorLocalConfiguration.load(Path.of(args[1]));
            if(probe){
                UUID source=UUID.fromString(args[2]);
                if(!source.toString().equals(args[2]))throw new IllegalArgumentException();
                var profile=config.profiles().stream()
                        .filter(value->source.equals(value.sourceId()))
                        .findFirst()
                        .orElseThrow(IllegalArgumentException::new);
                connectionProbe.accept(profile,secrets);
                output.println("Conexão Questor validada em modo somente leitura para a fonte informada.");
                return 0;
            }
            if("--validate".equals(args[0])){
                for(var profile:config.profiles())ConnectorLocalProfile.validateSecrets(profile,secrets);
                output.println("Configuração local válida. Conexões e permissões externas não foram testadas.");return 0;
            }
            var locks=Path.of(System.getProperty("user.home"),".finemp","connector","locks");
            try(var runtime=ConnectorRuntime.open(config,secrets,locks)){
                var shutdown=new Thread(runtime::close,"finemp-connector-shutdown");Runtime.getRuntime().addShutdownHook(shutdown);
                try{
                    output.println("FINEMP Connector: perfis com configuração local pronta: "+runtime.readyProfiles()+" de "+config.profiles().size()+".");
                    runtime.start();runtime.await();error.println("FINEMP Connector: todos os perfis foram interrompidos.");return 3;
                }
                catch(InterruptedException stop){Thread.currentThread().interrupt();return 0;}
                finally{runtime.close();try{Runtime.getRuntime().removeShutdownHook(shutdown);}catch(IllegalStateException exiting){/* JVM shutdown owns the hook. */}}
            }
        }catch(RuntimeException unavailable){
            error.println(probe
                    ?"FINEMP Connector: nova conexão Questor não pôde ser validada."
                    :"FINEMP Connector: configuração, segredo ou recurso local indisponível.");
            return probe?3:2;
        }
    }
}
