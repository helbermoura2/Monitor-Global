# Worker tsunami — CAP e TEX

Fontes oficiais: https://www.tsunami.gov/?page=tex (especificações 1.8 e 2.1), https://www.tsunami.gov/events/xml/PAAQCAP.xml e https://www.tsunami.gov/events/xml/PHEBCAP.xml.

CAP: validar status Actual, msgType Alert/Update/Cancel, sender, identifier, sent e references; preservar áreas e geometria por bloco info. Não interpretar falha HTTP, XML inválido ou ausência de alertas como cancelamento. Test/Exercise nunca devem disparar alertas reais. Não inferir nível nacional de severity CAP sem categoria explícita da autoridade.

TEX: obter exemplos e endpoint de distribuição oficiais antes de habilitar coleta. Preservar identificador, revisão, origem, previsão e observação separadamente. Não criar alerta nacional a partir de previsão de altura de onda.

Estado: integração ainda não habilitada; amostras CAP não puderam ser inspecionadas nesta etapa. Validar fixtures e compatibilidade dos consumidores antes de merge. Manter fontes existentes e orçamento de requisições. Telegram e laboratório são etapas posteriores.
