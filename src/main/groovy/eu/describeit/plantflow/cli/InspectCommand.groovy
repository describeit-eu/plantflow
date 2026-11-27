package eu.describeit.plantflow.cli

import eu.describeit.plantflow.ActivityDiagramParser
import eu.describeit.plantflow.Marshaller
import eu.describeit.plantflow.RequiredLabels
import eu.describeit.plantflow.engine.IncidenceMatrix
import eu.describeit.plantflow.engine.PetriNetStructure
import eu.describeit.plantflow.engine.Place
import eu.describeit.plantflow.engine.Transition
import groovy.transform.CompileStatic

import java.util.regex.Pattern

/**
 * The {@code inspect <file.puml>} subcommand: prints the Petri net an Activity
 * Diagram compiles to — Places with their role, Transitions with their kind
 * and guard/action label, Arcs — and ends with the required guard labels and
 * required action labels. Text output leaves out the Incidence Matrix;
 * {@code --json} emits one pretty-printed document
 * {places, transitions, arcs, requiredGuards, requiredActions, incidenceMatrix}.
 *
 * <p>Exit 0 when the diagram compiles, 1 when the file is unreadable or the
 * diagram is invalid (reported exactly like {@code validate}).
 */
@CompileStatic
class InspectCommand {

    private static final String ERR_UNREADABLE = 'Cannot read file'
    private static final String MSG_INVALID = 'Validation error'
    private static final String NONE = '(none)'

    private static final String ROLE_START = 'Start'
    private static final String ROLE_END = 'End'
    private static final String ROLE_PLACE = 'Place'
    private static final String ROLE_DECISION = 'Decision'
    private static final String ROLE_LOOP = 'Repeat Loop'
    private static final String ROLE_BRANCH = 'Branch'
    private static final String ROLE_MERGE = 'Merge'
    private static final String ROLE_ENDSWITCH_MERGE = 'Endswitch Merge'
    private static final String ROLE_FORK_BRANCH_END = 'Fork Branch End'
    private static final String ROLE_FORK_BRANCH = 'Parallel Branch'
    private static final String ROLE_JOIN = 'Join'
    private static final String ROLE_INTERMEDIATE = 'Intermediate'

    private static final String KIND_ACTION = 'Action'
    private static final String KIND_BRANCH = 'Branch'
    private static final String KIND_STRUCTURAL = 'Structural'

    /** Place role by label pattern; the first matching pattern wins. */
    private static final Map<Pattern, String> ROLE_BY_LABEL = [
        (~/^P_if_\d+_decision$/)         : ROLE_DECISION,
        (~/^P_switch_\d+_decision$/)     : ROLE_DECISION,
        (~/^P_repeat_.*$/)               : ROLE_LOOP,
        (~/^P_if_\d+_(then|else)$/)      : ROLE_BRANCH,
        (~/^P_switch_\d+_case_\d+$/)     : ROLE_BRANCH,
        (~/^P_if_\d+_endif$/)            : ROLE_MERGE,
        (~/^P_fork_\d+_merge$/)          : ROLE_MERGE,
        (~/^P_switch_\d+_endswitch$/)    : ROLE_ENDSWITCH_MERGE,
        (~/^P_fork_\d+_branch_\d+_end$/) : ROLE_FORK_BRANCH_END,
        (~/^P_fork_\d+_branch_\d+$/)     : ROLE_FORK_BRANCH,
        (~/^P_fork_\d+_join$/)           : ROLE_JOIN,
        (~/^P_\d+$/)                     : ROLE_INTERMEDIATE,
    ]

    int run(File file, boolean json, PrintStream out, PrintStream err) {
        if (!file.isFile() || !file.canRead()) {
            return reportUnreadableFile(file, json, out, err)
        }
        PetriNetStructure net
        try {
            net = new ActivityDiagramParser().parse(file)
        } catch (IllegalArgumentException e) {
            return reportInvalid(e.message, json, out, err)
        } catch (IOException e) {
            return reportInvalid(ValidateCommand.ioErrorMessage(e), json, out, err)
        }
        printNet(net, json, out)
        return PlantFlowCli.EXIT_SUCCESS
    }

    private static void printNet(PetriNetStructure net, boolean json, PrintStream out) {
        if (json) {
            out.println(Marshaller.toJson(jsonDocument(net), true))
        } else {
            printText(net, out)
        }
    }

    private static Map<String, Object> jsonDocument(PetriNetStructure net) {
        RequiredLabels required = RequiredLabels.collect(net)
        return [
            places         : net.places.collect { Place p -> [index: p.index, label: p.label, role: roleOf(p, net)] },
            transitions    : net.transitions.collect { Transition t -> transitionDoc(t) },
            arcs           : arcDocs(net),
            requiredGuards : required.guards,
            requiredActions: required.actions,
            incidenceMatrix: net.incidenceMatrix,
        ]
    }

    private static Map<String, Object> transitionDoc(Transition t) {
        return [index: t.index, label: t.label, kind: kindOf(t), actionKey: t.actionKey, guardKey: t.guardKey]
    }

    private static List<Map<String, Object>> arcDocs(PetriNetStructure net) {
        List<Map<String, Object>> arcs = []
        IncidenceMatrix matrix = net.incidenceMatrix
        Iterator<Place> placeIterator = net.places.iterator()
        while (placeIterator.hasNext()) {
            Place p = placeIterator.next()
            Iterator<Transition> transitionIterator = net.transitions.iterator()
            while (transitionIterator.hasNext()) {
                Transition t = transitionIterator.next()
                int inputWeight = matrix.getInputWeight(p.index, t.index)
                if (inputWeight > 0) {
                    Map<String, Object> arc = [from: "P${p.index}".toString(), fromLabel: p.label, to: "T${t.index}".toString(), toLabel: t.label, weight: inputWeight]
                    arcs << arc
                }
                int outputWeight = matrix.getOutputWeight(p.index, t.index)
                if (outputWeight > 0) {
                    Map<String, Object> arc = [from: "T${t.index}".toString(), fromLabel: t.label, to: "P${p.index}".toString(), toLabel: p.label, weight: outputWeight]
                    arcs << arc
                }
            }
        }
        return arcs
    }

    private static void printText(PetriNetStructure net, PrintStream out) {
        RequiredLabels required = RequiredLabels.collect(net)
        out.println('Places:')
        Iterator<Place> placeIterator = net.places.iterator()
        while (placeIterator.hasNext()) {
            Place p = placeIterator.next()
            out.println("  [${p.index}] ${p.label} (${roleOf(p, net)})")
        }
        out.println('Transitions:')
        Iterator<Transition> transitionIterator = net.transitions.iterator()
        while (transitionIterator.hasNext()) {
            Transition t = transitionIterator.next()
            out.println("  [${t.index}] ${t.label} (${transitionText(t)})")
        }
        out.println('Arcs:')
        printArcsText(net, out)
        out.println('Required labels:')
        out.println("  Guards: ${labelList(required.guards)}")
        out.println("  Actions: ${labelList(required.actions)}")
    }

    private static void printArcsText(PetriNetStructure net, PrintStream out) {
        IncidenceMatrix matrix = net.incidenceMatrix
        Iterator<Place> placeIterator = net.places.iterator()
        while (placeIterator.hasNext()) {
            Place p = placeIterator.next()
            Iterator<Transition> transitionIterator = net.transitions.iterator()
            while (transitionIterator.hasNext()) {
                Transition t = transitionIterator.next()
                int inputWeight = matrix.getInputWeight(p.index, t.index)
                if (inputWeight > 0) {
                    out.println("  P[${p.index}] ${p.label} -> T[${t.index}] ${t.label} (weight ${inputWeight})")
                }
                int outputWeight = matrix.getOutputWeight(p.index, t.index)
                if (outputWeight > 0) {
                    out.println("  T[${t.index}] ${t.label} -> P[${p.index}] ${p.label} (weight ${outputWeight})")
                }
            }
        }
    }

    private static String transitionText(Transition t) {
        String kind = kindOf(t)
        if (t.actionKey != null) {
            return "${kind}, action: ${t.actionKey}"
        }
        if (t.guardKey != null) {
            return "${kind}, guard: ${t.guardKey}"
        }
        return kind
    }

    private static String kindOf(Transition t) {
        if (t.actionKey != null) {
            return KIND_ACTION
        }
        if (t.guardKey != null) {
            return KIND_BRANCH
        }
        return KIND_STRUCTURAL
    }

    private static String roleOf(Place place, PetriNetStructure net) {
        if (place.is(net.startPlace)) {
            return ROLE_START
        }
        if (place.is(net.endPlace)) {
            return ROLE_END
        }
        String label = place.label
        Iterator<Map.Entry<Pattern, String>> entries = ROLE_BY_LABEL.entrySet().iterator()
        while (entries.hasNext()) {
            Map.Entry<Pattern, String> entry = entries.next()
            if (entry.key.matcher(label).matches()) {
                return entry.value
            }
        }
        return ROLE_PLACE
    }

    private static String labelList(List<String> labels) {
        return labels.isEmpty() ? NONE : labels.join(', ')
    }

    private static int reportUnreadableFile(File file, boolean json, PrintStream out, PrintStream err) {
        String message = "${ERR_UNREADABLE}: '${file.path}'"
        emit([error: message], json, out) {
            err.println(message)
        }
        return PlantFlowCli.EXIT_FAILURE
    }

    private static int reportInvalid(String message, boolean json, PrintStream out, PrintStream err) {
        emit([error: message], json, out) {
            err.println("${MSG_INVALID}: ${message}")
        }
        return PlantFlowCli.EXIT_FAILURE
    }

    /**
     * Emits one result: the payload as a pretty-printed JSON document on out in
     * --json mode, otherwise runs the text fallback.
     */
    private static void emit(Map<String, Object> payload, boolean json, PrintStream out, Closure<?> textFallback) {
        if (json) {
            out.println(Marshaller.toJson(payload, true))
        } else {
            textFallback.call()
        }
    }
}
