package dev.opscopilot.agent;

import java.time.*;
import java.util.*;

/** 固定业务日的不可变条件快照。sources 记录各字段最近一次显式修改的轮次，未出现的字段沿用默认值。 */
record ConversationState(Metric metric, Activity activity, Region region, Platform platform,
                         LocalDate day, ZoneId zone, Currency currency, Map<String,Integer> sources) {
    enum Metric { NET, GROSS }
    enum Activity { DAILY, D11 }
    enum Region { ALL, SOUTH }
    enum Platform { ALL, IOS, ANDROID }
    enum Command {
        NET, GROSS, D11, SOUTH, IOS, ANDROID, CLEAR_PLATFORM, QUERY, PROPOSE;
        static Command parse(String text) {
            return switch (text.strip().replace(" ","")) {
                case "实收" -> NET;
                case "毛收" -> GROSS;
                case "换双11" -> D11;
                case "只看华南" -> SOUTH;
                case "只看iOS" -> IOS;
                case "只看Android" -> ANDROID;
                case "全部平台" -> CLEAR_PLATFORM;
                case "查询" -> QUERY;
                case "发礼包" -> PROPOSE;
                default -> throw new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.BAD_REQUEST,"Unsupported command");
            };
        }
    }
    static ConversationState initial() {
        return new ConversationState(Metric.NET, Activity.DAILY, Region.ALL, Platform.ALL,
                LocalDate.of(2026,11,11),ZoneId.of("Asia/Shanghai"),Currency.getInstance("CNY"),Map.of());
    }
    ConversationState apply(Command cmd,int turn) {
        // 复制来源映射以保留修改前的快照，清空平台也要记为一次明确修改。
        var src = new TreeMap<>(sources);
        String slot = switch (cmd) {
            case NET,GROSS -> "metric";
            case D11 -> "activity";
            case SOUTH -> "region";
            case IOS,ANDROID,CLEAR_PLATFORM -> "platform";
            default -> null;
        };
        if (slot!=null) src.put(slot,turn);
        return new ConversationState(switch(cmd) {
            case NET -> Metric.NET;
            case GROSS -> Metric.GROSS;
            default -> metric;
        },cmd==Command.D11 ? Activity.D11 : activity,cmd==Command.SOUTH ? Region.SOUTH : region,
            switch(cmd) {
                case IOS -> Platform.IOS;
                case ANDROID -> Platform.ANDROID;
                case CLEAR_PLATFORM -> Platform.ALL;
                default -> platform;
            },day,zone,currency,Map.copyOf(src));
    }
}
