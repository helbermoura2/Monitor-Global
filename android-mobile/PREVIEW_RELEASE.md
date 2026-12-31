# Argos Orbis Celular · 0.1.130 — Todos os alertas da TV no celular, sem voz

- O Argos celular agora produz todos os alertas que a TV produz, para o Mosaico Mobile desenhar em L igual à TV e sem narração: Defesa Civil/CAP nacional e INMET com validade até 6 horas, cell broadcast capturado no próprio aparelho em 20 segundos uma vez só, CGE São Paulo todos e só quando o estado muda, tempestade e granizo da Liberdade com os cooldowns da TV, cotações dólar/Brent no minuto 15 com fechado rotulado, resumo diário estruturado depois da meia-noite, previsão completa com forecastJson nos slots das 11h30 e 23h45, boletim horário e boletim de satélite GOES com frame real.
- Mesmas fontes e regras da TV, sem inventar dado: municipal só onde você está, severo/extremo uma vez só, tempos firmados da TV em cada categoria e dedupe marcado só depois da exibição confirmada no Mosaico Mobile, para nada se perder nem repetir.
- Sem o Mosaico Mobile assistindo, o aviso não é marcado como exibido e a próxima consulta tenta de novo; o Android pode atrasar verificações em segundo plano.

# Argos Orbis Celular · 0.1.129 — Alertas no Mosaico Mobile iguais aos da TV

- Os avisos do Argos celular chegam ao Mosaico Mobile em L com a categoria da TV: sismo e tsunami com origem, magnitude e mapa quando a fonte traz, e chuva, tempo e resumo diário pela rota de cada um, sem inventar campo que o celular não tem.
- A confirmação de exibição é de verdade, como na TV: o aviso só conta como exibido no primeiro quadro em primeiro plano, quem espera a vez na fila não vira aviso duplicado e o segundo aviso aguarda sem atropelar o primeiro.
- O alarme de chuva local e o boletim de hoje e amanhã também vão ao Mosaico Mobile em L, com os fatos reais do eco de radar; sem o Mosaico Mobile instalado, o envio falha em silêncio e a notificação do Argos continua valendo.

# Argos Orbis Celular · 0.1.128 — Chuva nas próximas 24 horas

- Na tela Clima, o gráfico Chuva das próximas 24 horas continua em porcentagem de probabilidade do Open-Meteo, agora com o símbolo % no eixo e nos pontos rotulados, para ninguém confundir 82% de chance com 82 mm.
- A linha de resumo abaixo do gráfico ganha o volume estimado em mm das 24 horas, da mesma estimativa do Open-Meteo; se o dado de volume não vier, nenhum número é inventado.

# Argos Orbis Celular · 0.1.115 — Alarme de chuva

- Novo cartão em Clima e aviso local quando um eco de chuva está a caminho do município escolhido ou do GPS opcional.
- Mostra distância arredondada do eco mais próximo, intensidade e área em escala de 0 a 10, direção e velocidade do deslocamento e chegada estimada, usando os quadros observados RainViewer do Radar AI.
- Sem precisão falsa: movimento ou chegada só aparecem quando a correlação entre quadros é confiável; sem eco não confirma ausência de chuva nem cobertura.
- Verificação aprox. a cada 15 min com notificações ativas, sem rastreamento de GPS em segundo plano; o Android pode atrasar.

# Próxima versão — radar observado só RainViewer

- Radar de chuva observado passa a ser somente RainViewer (radar principal, Storm Tracker e candidatos experimentais de supercélula com modelo); os painéis e camadas do radar antigo foram removidos do mapa Brasil.
- Satélite: imagem Esri World Imagery de base com o infravermelho GOES-19 por cima em transparência ajustável, com crédito e horário da fonte.
- Monitor Brasil segue por modelo (Open-Meteo/DWD ICON e GFS), sem regiões de pares de radar.

# Argos Orbis Celular · 0.1.74

- Ativação opcional da captura local de alertas severos e extremos da Defesa Civil em Mais → Informações técnicas → Captura local · Defesa Civil.

# Argos Orbis Celular · 0.1.73

- A previsão semanal inclui o ECMWF IFS na comparação dos acumulados diários de chuva.

# Argos Orbis Celular · 0.1.72

- A comparação de chuva consulta a seleção automática, GFS e ICON juntos, e indica divergências e a hora da consulta.

# Argos Orbis Celular · 0.1.71

- O mapa de chuva semanal mostra manchas em uma grade de 0,25°, quadros de uma hora e o volume previsto no ponto marcado.

# Argos Orbis Celular · 0.1.70

- A previsão semanal abre um mapa regional animado de chuva em blocos de três horas e permite comparar os acumulados de GFS e ICON.

# Argos Orbis Celular · 0.1.69

- A previsão semanal destaca a aba Previsão e separa mínima, máxima, chance de chuva e volume em cartões expansíveis.

# Argos Orbis Celular · 0.1.68

- A previsão semanal atualiza o cache anterior de três dias ao abrir o painel.

# Argos Orbis Celular · 0.1.67

- Clima mostra a previsão para os próximos sete dias no município selecionado no mapa.

# Argos Orbis Celular · 0.1.64 de teste

- Notificações opcionais da previsão de hoje e amanhã para a Liberdade, com horários de referência às 11h30 e 23h45 BRT.

# Argos Orbis Celular · 0.1.63 de teste

- Clima volta a destacar Tempo severo. Chuva agora usa cartografia escura, com mais espaço para o mapa e os nomes acima da precipitação.

# Argos Orbis Celular · 0.1.62 de teste

- Clima tem atalhos de camada, legenda compacta do radar e um cartão de chuva por município com gráfico expansível.

# Argos Orbis Celular · 0.1.61 de teste

- O mapa de Clima preenche a área disponível, com camadas no topo, linha do tempo na base e detalhes acessíveis sem perder o enquadramento.

# Argos Orbis Celular · 0.1.60 — alertas oficiais CAP nacionais

- Central de Alertas: nova seção Brasil com Severos e Extremos oficiais, área, emissor, emissão e validade.
- Dados CAP nacionais são informativos e não geram novo Cell Broadcast; os avisos SP e a ponte entre os dois celulares e a TV continuam inalterados.
- Se o instantâneo estiver velho ou indisponível, o app não informa falsamente que não há perigo. Consulta nacional no máximo a cada cinco minutos com a Central aberta.
- Preserva o vínculo com a TV e a mesma identidade de assinatura do aplicativo.

# Argos Orbis Celular · 0.1.59 de teste — identificar qual aparelho enviou primeiro

- Na ponte da Defesa Civil, cada alerta carrega uma identificação mínima do aparelho: **Galaxy S25 Ultra**, **Nothing Phone 1** ou **Celular Android**. A identificação automática usa apenas fabricante/modelo público do Android, sem IMEI, número de telefone, série ou localização.
- É possível corrigir o nome exibido em **Teste de alertas Severos/Extremos → Identificar este celular** (Automático, Galaxy S25 Ultra ou Nothing Phone 1).
- O campo **Última tentativa** passa a informar qual aparelho chegou primeiro ao Worker. A ordem considera o relógio do servidor, não o horário local dos telefones, e a confirmação do Worker ainda não significa exibição na TV.
- O recurso permanece voluntário, desativado por padrão em instalações novas, e usa os mesmos vínculos já existentes com a TV. Não é necessário gerar um novo código após atualizar.
- A TV precisa da 1.0.144 e do Worker atualizado para mostrar o primeiro e o segundo emissor no diagnóstico. Testes manuais nunca se misturam aos alertas reais.

# Argos Orbis Celular · 0.1.58 de teste — encaminhamento para a TV

- O diagnóstico experimental de Cell Broadcast agora permite **vincular o celular à TCL P7K com código temporário de oito dígitos**, ativar o envio e executar **Enviar TESTE para a TV pelo Worker**.
- Depois de autorizar Acessibilidade ou notificações, se o Android expuser a janela de um **novo** Alerta Severo/Extremo, o Argos Orbis tentará encaminhar a mensagem automaticamente. Não utiliza SMS 40199 nem dá acesso privilegiado ao Cell Broadcast.
- O encaminhamento é **desativado por padrão**; os registros visualizados no histórico do sistema não são encaminhados. Teste e evento recebido têm rótulos distintos na tarja da TV; captura do celular não equivale a CAP validado.
- Instruções para desfazer o recurso sem alterar os demais aplicativos: android-mobile/docs/CIVIL_PHONE_TV_BRIDGE_ROLLBACK.md.

# Argos Orbis Celular · 0.1.57 de teste (diagnóstico experimental)

- Em **Mais → Informações técnicas e atualização → Teste de alertas Severos/Extremos**, ativa um teste local e voluntário de acessibilidade e acesso a notificações do sistema.
- Identifica janelas que contenham *Alerta severo/extremo* e *Defesa Civil* em aplicativos de alertas do sistema. Registra apenas texto compatível no próprio aparelho; não envia dados ao Worker nem à TV.
- Permite testar com janela SIMULADA e com alertas exibidos no histórico do Android. Nenhum desses testes comprova, por si só, o recebimento de um novo Cell Broadcast.
- O diagnóstico está disponível apenas na prévia Android. A versão de produção da TV não foi alterada.

# Argos Orbis Celular · 0.1.55 de teste

- A Central de Alertas mostra avisos severos e extremos da Defesa Civil que atingem São Paulo capital, quando a consulta oficial se encontra atualizada.

# Argos Orbis Celular · 0.1.54 de teste

- Tempo severo destaca as células com descargas do GOES-19 com pequenos ícones de raio pulsantes.

# Argos Orbis Celular · 0.1.53 de teste

- Clima prioriza o horizonte de até 24 horas. O mapa municipal tem uma linha do tempo hora a hora e um gráfico de chuva acumulada.

# Argos Orbis Celular · 0.1.52 de teste

- O mapa do clima mostra os detalhes do item selecionado em uma única ficha legível abaixo do mapa.

# Argos Orbis Celular · 0.1.51 de teste

- Mapa meteorológico maior, modo de ampliação, legenda e contagens abaixo do mapa. Grupos de raios se expandem ao aproximar.

# Argos Orbis Celular · 0.1.50 de teste

- O mapa mostra uma hora de raios, escala aproximada do radar e fichas experimentais de células com eco intenso e atividade elétrica.

# Argos Orbis Celular · 0.1.49 de teste

- Tempo severo reúne radar, satélite, detecções do GOES-19 e alertas municipais do Cemaden no mapa.
- O mapa de previsão municipal identifica a hora de referência da chuva e resume as três próximas horas completas.

# Argos Orbis Celular · 0.1.48 de teste

- Clima explica o acumulado da sequência mais chuvosa na previsão por hora, aponta a hora de maior volume e descreve possíveis efeitos conforme a previsão.

# Argos Orbis Celular · 0.1.47 de teste

- O card 3D usa os pesos de Cormorant Garamond e Inter do cartão cartográfico, com o mesmo tratamento tipográfico na imagem e no vídeo.

# Argos Orbis Celular · 0.1.46 de teste

- Ajusta o espaço abaixo do bloco 3D no card para afastá-lo da moldura.

# Argos Orbis Celular · 0.1.45 de teste

- O PNG e o primeiro quadro do tour usam a perspectiva do bloco 3D com topo e duas faces visíveis. O compartilhamento aguarda o relevo quando a consulta está em andamento.

# Argos Orbis Celular · 0.1.44 de teste

- O Subsolo 3D pode ser compartilhado como PNG ou vídeo MP4 do tour, com a mesma moldura cartográfica em ambos.

# Argos Orbis Celular · 0.1.43 de teste

- Corrige o PNG do Subsolo 3D para preservar título, localização e moldura.

# Argos Orbis Celular · 0.1.42 de teste

- Formulário de lugares salvos com o visual do aplicativo.
- O Subsolo 3D exibe dados do catálogo e exporta a vista atual em PNG pelo compartilhamento do Android.

# Argos Orbis Celular · 0.1.41 de teste

- Nova aparência para navegação, botões e detalhes do sismo, com painéis próprios para análise e subsolo 3D.

# Argos Orbis Celular · 0.1.40 de teste

- Subsolo 3D e tour nos detalhes de sismos com coordenadas. A visualização usa a profundidade do catálogo e permite alternar entre topo e corte.
- Lugares salvos com raio e magnitude configuráveis. A verificação em segundo plano usa o catálogo USGS.

# Argos Orbis Celular · 0.1.39 de teste

- Quando o ShakeMap não chega a tempo, o vídeo pode mostrar faixas de intensidade estimadas a partir de magnitude, profundidade e distância ao epicentro.

# Argos Orbis Celular · 0.1.38 de teste

- O replay mostra a evolução do modelo oficial de ruptura ou revela as áreas por intensidade do ShakeMap, conforme os dados disponíveis.

# Argos Orbis Celular · 0.1.37 de teste

- O replay mantém o card cartográfico do compartilhamento, com animação contida no mapa.

## Argos Orbis Celular · 0.1.36 de teste

- Novo vídeo de sismo com mapa em tela cheia e revelação da intensidade. O botão de vídeo aparece para sismos brasileiros e eventos M6+ com coordenadas.

## Argos Orbis Celular · 0.1.35 de teste

- A análise sísmica identifica os dados do catálogo, os tópicos selecionados pela IA e as explicações científicas do Argos Orbis.
- O compartilhamento de eventos abre o seletor do Android com o PNG cartográfico. O renderizador tenta novamente com a arte incluída no app se a primeira geração falhar.

## Argos Orbis Celular · 0.1.34 de teste

- O cartão cartográfico de compartilhamento vem incluído no aplicativo. Os mapas continuam sendo consultados no momento da geração.

## Argos Orbis Celular · 0.1.32 de teste

- **Compartilhar evento** gera uma imagem cartográfica vertical para sismos e boletins de tsunami e abre o menu de compartilhamento do Android.

## Histórico · 0.1.27 de teste

- A barra inferior reúne **Início, Sismos, Clima, Avisos e Mais**. O mapa sísmico fica em Sismos. Os mapas de chuva e satélite ficam em Clima e preservam a aba ativa.
- Avisos dá acesso direto a tsunamis, boletins e resumo diário. Mais reúne notificações, atualização, diagnóstico e o canal oficial.
- Listas mais compactas, tipografia legível, controles com feedback de toque, indicador animado da aba ativa e um pulso discreto ao selecionar um epicentro. A interface respeita a opção de reduzir movimento e preserva a animação oficial do olho.
- Quem já usa a prévia pode atualizar em **Mais → Atualização do aplicativo** depois de instalar esta versão. Na versão anterior, a opção está em **Avisos → Configurar notificações → Informações técnicas e atualização do aplicativo**.

## Histórico · 0.1.23 de teste

O nome exibido pelo Android nas notificações e no ícone agora é **Argos Orbis** (sem o sufixo “· Teste”). O aplicativo agora usa o símbolo Olho de Argos e o nome Argos Orbis no Android. Continua sendo uma prévia, identificada no número da versão **0.1.23-teste** dentro de **Avisos e fontes**, e mantém o mesmo pacote e certificado para atualização sem perder dados. As notificações de teste local continuam explicitamente identificadas como testes; os boletins normais não recebem essa marca.

## Correções preservadas da 0.1.14

Leitura de chuva unificada na tela Tempo e no Início.

- Condições de chuva usam a previsão por minuto quando ela está disponível; uma condição do modelo horário, como garoa, não é apresentada como chuva agora quando a série por minuto indica chegada posterior.
- Acumulados dos próximos 30 e 60 minutos, gráfico, distribuição entre as duas meias horas e intensidade máxima vêm da mesma série e do mesmo instante de referência. Volume em mm é separado de intensidade em mm/h.
- A projeção textual de 30 minutos que vinha de outra consulta deixa de aparecer acima do quadro de chuva. Narrativas horárias com afirmações de precipitação não substituem a leitura por minuto; contexto de IA sobre outros dados horários continua disponível quando válido.
- A chuva aparece antes das próximas horas. Falha ao carregar os dados horários é identificada como falta de dados, sem sugerir tempo seco, e oferece nova tentativa. Consultas interrompidas não mantêm um bloqueio de cinco minutos ao voltar à tela.
- As colunas horárias têm intervalos explícitos e volumes por uma hora, diferenciando-os da janela móvel de 60 minutos.

Exemplo de interpretação: 0,1 mm nos próximos 30 minutos e 1,3 mm nos próximos 60 minutos indicam 1,2 mm estimados na segunda meia hora; não significam intensidades instantâneas diferentes. Os valores reais do aplicativo continuam vindo das fontes, sem números de exemplo inseridos na interface.

Mantém radar e notificações da versão anterior e a mesma assinatura para atualização. Previsões são estimativas para um ponto da Liberdade, São Paulo, sujeitas a mudanças.

A tela principal agora usa o olho oficial compacto; o cabeçalho e as páginas de avisos mostram `argosorbis.com.br`, e os botões públicos levam a `https://argosorbis.com.br/` e `https://t.me/argosorbis`. O pacote e os tópicos históricos de notificações permanecem inalterados para preservar as atualizações e assinaturas existentes.

## Correção visual dia/noite
O desenho do tempo agora usa a posição solar calculada para a Liberdade, São Paulo, na hora consultada. Nas condições de céu limpo ou parcialmente nublado, mostra **lua à noite** e **sol de dia**, inclusive na previsão por hora. Os dados, nomes das condições, horários da previsão e alertas continuam vindos das mesmas fontes; não muda nenhuma informação meteorológica. O cálculo não depende do fuso definido no aparelho nem exige acesso à localização ou rede adicional.

## Logo oficial animado no cabeçalho
O olho do Argos Orbis usa a mesma ilustração vetorial nativa da TV: o ponteiro gira, os anéis permanecem parados e o olho pisca discretamente. A animação para quando o app fica invisível e respeita as animações desativadas do Android. Não há GIF, downloads de imagens ou mudanças nas notificações e APIs.

## Ícone de instalação — opção 3
Ícone do lançador Android atualizado com fundo preto quase puro, brilho ciano discreto atrás do olho/radar e contorno dourado. Atualização visual aplicada também à Android TV. O logo animado do cabeçalho permanece como antes; o ícone de instalação é estático, conforme o Android.

## Mapas avançados do Brasil · 0.1.21
- Contornos estaduais (27 UFs) com nome da UF e cores de alto contraste; fonte: malhas simplificadas do IBGE, empacotadas no APK. Consulta offline mesmo sem conexão para as linhas.
- Municípios visíveis a partir de zoom 8, **somente no estado enquadrado**, para economizar memória e bateria. SP (645 municípios) vem no APK; os demais estados são baixados sob demanda de um conjunto público GeoJSON versionado e imutável. Se a rede falhar, o app mantém os limites estaduais.
- Menu **Limites: desligados / estados / municípios**, em mapa de eventos, chuva e meteorologia brasileira; seleção de áreas mostra município/UF e coordenadas. Ao selecionar um município no mapa meteorológico, aparece um botão de consulta da previsão pontual (sem consultar automaticamente).
- Marcadores sísmicos agrupados em zoom baixo; toques exibem magnitude, profundidade, fonte e data reais, com botão Ver detalhes. Filtros por Brasil, 1h/24h/7d disponíveis e magnitude mínima, condicionados aos dados recebidos.
- Controles compactos, mapa mais alto, legenda e transparência do satélite; navegação 'Clima' e manutenção da identidade Argos Orbis.
- Previsão pontual Open-Meteo do município selecionado: novos campos **umidade, sensação térmica e rajadas** se fornecidos pela fonte. Ausências são exibidas como traço, sem interpolação ou suposições.
- Satélite e radar são **imagens observadas**, enquanto chuva em minutos e a meteorologia da cidade são **previsões de modelos**; escalas/cores de imagens não representam diretamente risco meteorológico.

**Limites:** As malhas simplificadas servem à orientação visual, não a decisões cadastrais; podem estar desatualizadas. O filtro "7 dias" atua apenas sobre os eventos presentes no catálogo consultado, sem prometer histórico completo. A busca municipal permanece acessível para localidades sem contorno disponível.

A versão mantém o mesmo pacote de testes, push, assinatura e canal de atualização; não altera Cloudflare, Alexa, Worker, localização nem exige chave paga.


## Mapa de eventos mais limpo · 0.1.22

- Controles de limites estaduais/municipais e filtros ficam recolhidos inicialmente. Painel de imagens de satélite menor e janelas de eventos livres de sobreposições.
- Remove a duplicidade de zoom do Android WebView, preservando os controles nativos do mapa.
- O mapa abre com foco no Brasil; o botão **Enquadrar eventos** permite visualizar o catálogo disponível no mundo.
- Boletins oficiais de tsunami **sem ameaça**, informativos, encerrados ou sem classificação confirmada ficam no histórico, não como pinos que pareçam aviso ativo; mapa conserva avisos de tsunami classificados como warning/watch/advisory. Data e fonte dos boletins são preservadas.
- Nenhuma alteração de provedores, critérios de aviso, Worker ou notificações. A série de eventos continua limitada aos itens realmente retornados pela fonte.


## Chuva: redesenho fiel à identidade Argos Orbis · 0.1.23

- Nova disposição do radar no mapa com fundo preservado, bordas arredondadas, selo discreto “Chuva na região”, chip recolhível de divisões IBGE, zoom e centralização agrupados, horário e fonte no próprio rodapé do mapa e legenda compacta sem esconder a precipitação.
- Barra de histórico/previsão mais legível com controles de reprodução, relógio da fonte e atualização preservados.
- Card de previsão passa a mostrar um título mais curto e cauteloso em horas/minutos, acumulado em mm durante o período realmente disponível e horário/intensidade do pico em mm/h quando presentes, mantendo o gráfico por minuto fiel aos dados (sem inventar suavização).
- Quando acessado pela aba Mapa, remove o botão de voltar redundante e libera altura; o acesso vindo da aba Clima preserva retorno compacto.
- A foto do novo layout era apenas um exemplo de design: **nenhum valor de 9,7 mm, previsão às 20:30 ou imagem de chuva ilustrada foi codificado como dado real**. A tela consulta as mesmas rotas Rainbow Weather e continua identificando falhas ou desatualização.
- Mesmo package, mesmo canal de atualização e mesmo fluxo de assinatura e notificações. Nenhuma alteração na TV, Cloudflare, alertas sísmicos ou Telegram.
