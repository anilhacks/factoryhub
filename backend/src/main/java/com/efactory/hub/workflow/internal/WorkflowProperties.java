package com.efactory.hub.workflow.internal;

import com.efactory.hub.iam.Audience;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/** Status machines from {@code workflows.yml} (D-26). */
@ConfigurationProperties("factoryhub.workflow")
record WorkflowProperties(List<Definition> definitions, Duration escalationCheck) {

    WorkflowProperties {
        definitions = definitions == null ? List.of() : List.copyOf(definitions);
    }

    record Definition(String code, String name, String recordType, Audience audience, List<Status> statuses,
            List<Action> actions) {

        Definition {
            statuses = statuses == null ? List.of() : List.copyOf(statuses);
            actions = actions == null ? List.of() : List.copyOf(actions);
        }
    }

    record Status(String code, String name) {
    }

    record Action(String code, String name, List<String> from, String to, Actor by, String permission,
            boolean reasonRequired, List<String> gates, TaskSpec opensTask) {

        Action {
            from = from == null ? List.of() : List.copyOf(from);
            gates = gates == null ? List.of() : List.copyOf(gates);
        }
    }

    enum Actor {
        COMPANY, STAFF, SYSTEM
    }

    record TaskSpec(String code, String title, String permission, Duration dueIn, List<String> escalateTo) {

        TaskSpec {
            escalateTo = escalateTo == null ? List.of() : List.copyOf(escalateTo);
        }
    }
}
