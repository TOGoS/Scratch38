package net.nuke24.togetl.org;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.io.IOException;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.nuke24.togetl.ValueWithLocation;
import net.nuke24.togetl.util.LineChunker;
import net.nuke24.togetl.util.Sink;

/**
 * Parses Org lines as they are pushed in, one at a time.
 *
 * <p>Push each line as {@code Optional.of(line)} - a
 * {@code ValueWithLocation<String>}, so the document's own numbering (and
 * source name) arrives with it ({@link LineChunker} turns byte blocks into
 * these; code holding lines can construct them directly). Push
 * {@code Optional.empty()} once, after the last line; then
 * {@link #document()} returns the parsed document.</p>
 */
public final class OrgParser implements Sink<ValueWithLocation<String>> {
	private static final Pattern HEADING =
			Pattern.compile("^(\\*+)[ \t]+(.*)$", Pattern.UNIX_LINES);
	private static final Pattern TAGS =
			Pattern.compile("(:[^\\s:]+(?::[^\\s:]+)*:)\\s*$", Pattern.UNIX_LINES);
	private static final Pattern PRIORITY =
			Pattern.compile("\\[#([A-Za-z0-9])\\]", Pattern.UNIX_LINES);
	private static final Pattern PROPERTY =
			Pattern.compile("^\\s*:([^:\\s]+):[ \t]*(.*)$", Pattern.UNIX_LINES);
	private static final Pattern DRAWER =
			Pattern.compile("^\\s*:([A-Za-z0-9_@#%+-]+):[ \t]*$", Pattern.UNIX_LINES);
	private static final Pattern DRAWER_END =
			Pattern.compile("^\\s*:END:[ \t]*$", Pattern.CASE_INSENSITIVE | Pattern.UNIX_LINES);
	private static final Pattern PLANNING_START =
			Pattern.compile("^\\s*(SCHEDULED|DEADLINE|CLOSED):[ \t]*(.*)$", Pattern.UNIX_LINES);
	private static final Pattern PLANNING =
			Pattern.compile("(SCHEDULED|DEADLINE|CLOSED):[ \t]*(<\\d{4}-[^>\\n]*>|\\[\\d{4}-[^\\]\\n]*\\])", Pattern.UNIX_LINES);
	private static final Pattern DIRECTIVE =
			Pattern.compile("^\\s*#\\+([A-Za-z0-9_-]+):[ \t]*(.*)$", Pattern.UNIX_LINES);
	private static final Pattern BLOCK_BEGIN =
			Pattern.compile("^\\s*#\\+begin_([A-Za-z0-9_-]+)(?:[ \t]+(.*))?$", Pattern.CASE_INSENSITIVE | Pattern.UNIX_LINES);
	private static final Pattern BLOCK_END =
			Pattern.compile("^\\s*#\\+end_([A-Za-z0-9_-]+)[ \t]*$", Pattern.CASE_INSENSITIVE | Pattern.UNIX_LINES);
	private static final Pattern TABLE_ROW =
			Pattern.compile("^\\s*\\|(.*?)\\|?\\s*$", Pattern.UNIX_LINES);
	private static final Pattern TABLE_SEPARATOR =
			Pattern.compile("^\\s*\\|-.*$", Pattern.UNIX_LINES);
	private static final Pattern LINK =
			Pattern.compile("\\[\\[([^\\]]+)\\](?:\\[([^\\]]*)\\])?\\]", Pattern.UNIX_LINES);
	private static final Pattern TIMESTAMP =
			Pattern.compile("(<\\d{4}-[^>\\n]*>|\\[\\d{4}-[^\\]\\n]*\\])", Pattern.UNIX_LINES);
	private static final Pattern CHECKBOX =
			Pattern.compile("(^|\\s)\\[( |x|X|-)\\](?=\\s|$)", Pattern.UNIX_LINES);
	
	private static final List<String> DEFAULT_TODO_KEYWORDS = Arrays.asList(
			"TODO", "DONE", "WAIT", "WAITING", "HOLD", "STARTED", "NEXT",
			"CANCELLED", "CANCELED", "IDEA", "PROJ");
	
	private boolean bom;
	private boolean ended;
	private int lineIndex = -1; // fallback counting starts before line 0
	private final List<OrgHeading> headings = new ArrayList<OrgHeading>();
	private final List<OrgDirective> directives = new ArrayList<OrgDirective>();
	private final List<OrgTable> tables = new ArrayList<OrgTable>();
	private final List<OrgDiagnostic> diagnostics = new ArrayList<OrgDiagnostic>();
	private final Set<String> todoKeywords = new HashSet<String>();
	private boolean todoDirectiveSeen;
	private final Set<String> customIds = new HashSet<String>();
	private OrgHeading currentHeading;
	private int headingIndex = -1;
	private OrgTable currentTable;
	// Affiliated keywords: NAME/
	// TBLNAME/CAPTION/LABEL/ATTR_* describe the element starting on the
	// immediately following line; a blank line or any other content breaks
	// the adjacency. TBLNAME is a legacy synonym of NAME.
	private String pendingName;
	private String pendingCaption;
	private String pendingLabel;
	private final List<String> pendingAttributes = new ArrayList<String>();
	private boolean inBlock;
	private String blockName;
	private int blockLineIndex;
	private boolean inDrawer;
	private String drawerName;
	private int drawerLineIndex;
	private OrgDocument document;
	
	@Override
	public void accept(Optional<ValueWithLocation<String>> item) throws IOException {
		if (ended) {
			throw new IllegalStateException("input already ended");
		}
		if (item.isPresent()) {
			acceptLine(item.get());
		} else {
			ended = true;
			finish();
		}
	}
	
	/** The parsed document. Available only after {@code Optional.empty()} has been pushed. */
	public OrgDocument document() {
		if (document == null) {
			throw new IllegalStateException("Org input has not been finished");
		}
		return document;
	}
	
	/**
	 * Handles one line. A leading UTF-8 byte order mark (decoded as U+FEFF)
	 * on the first line is recorded and removed.
	 */
	private void acceptLine(ValueWithLocation<String> source) {
		String text = source.value;
		if (text.indexOf('\n') >= 0) {
			throw new IllegalArgumentException("Org line contains LF; push lines without terminators");
		}
		Integer located = source.location == null || source.location.position == null
				? null : source.location.position.getLineOffset();
		lineIndex = located != null ? located.intValue() : lineIndex + 1;
		String line = text;
		if (lineIndex == 0 && line.startsWith("\uFEFF")) {
			bom = true;
			line = line.substring(1);
		}
		
		if (inBlock) {
			Matcher blockEnd = BLOCK_END.matcher(line);
			if (blockEnd.matches() && blockEnd.group(1).equalsIgnoreCase(blockName)) {
				inBlock = false;
				blockName = null;
			}
			return;
		}
		Matcher blockBegin = BLOCK_BEGIN.matcher(line);
		if (blockBegin.matches()) {
			inBlock = true;
			blockName = blockBegin.group(1);
			blockLineIndex = lineIndex;
			currentTable = null;
			clearPendingAffiliation();
			return;
		}
		
		Matcher headingMatch = HEADING.matcher(line);
		if (headingMatch.matches()) {
			if (inDrawer) {
				// A heading opens its section regardless; report the unclosed
				// drawer and keep parsing so one run lists every such problem.
				diagnostics.add(new OrgDiagnostic(drawerLineIndex, unclosedDrawerMessage(drawerName)));
			}
			currentHeading = parseHeading(headingMatch, lineIndex);
			headings.add(currentHeading);
			headingIndex++;
			inDrawer = false;
			drawerName = null;
			currentTable = null;
			clearPendingAffiliation();
			return;
		}
		
		if (inDrawer) {
			if (DRAWER_END.matcher(line).matches()) {
				inDrawer = false;
				drawerName = null;
				return;
			}
			if (!"PROPERTIES".equalsIgnoreCase(drawerName)) {
				return; // other drawers (e.g. :LOGBOOK:) hold arbitrary content
			}
			Matcher propertyMatch = PROPERTY.matcher(line);
			if (propertyMatch.matches()) {
				String key = propertyMatch.group(1).trim();
				String value = propertyMatch.group(2).trim();
				currentHeading.addProperty(new OrgProperty(
						key, value, lineIndex, propertyMatch.start(1)));
				if ("CUSTOM_ID".equalsIgnoreCase(key) && !value.isEmpty()) {
					if (!customIds.add(value)) {
						diagnostics.add(new OrgDiagnostic(lineIndex,
								"duplicate CUSTOM_ID " + value, OrgDiagnostic.Severity.WARNING));
					}
					currentHeading.setCustomId(value);
				}
				return;
			}
			// A bogus entry ends the drawer; real org re-parses the line in
			// context rather than guessing the run was a drawer.
			diagnostics.add(new OrgDiagnostic(
					lineIndex, "line inside :PROPERTIES: is not ':key: value': " + line.trim()));
			inDrawer = false;
			drawerName = null;
		}
		
		Matcher directiveMatch = DIRECTIVE.matcher(line);
		if (directiveMatch.matches()) {
			String name = directiveMatch.group(1);
			String value = directiveMatch.group(2).trim();
			directives.add(new OrgDirective(
					name, value, lineIndex, directiveMatch.start(1), headingIndex));
			if (updateTodoKeywords(name, value, todoKeywords)) {
				todoDirectiveSeen = true;
			}
			String upper = name.toUpperCase(Locale.ROOT);
			if ("NAME".equals(upper) || "TBLNAME".equals(upper)) {
				// TBLNAME is a legacy synonym of NAME; the spelling survives
				// in the directives list.
				pendingName = value;
			} else if ("CAPTION".equals(upper)) {
				pendingCaption = value;
			} else if ("LABEL".equals(upper)) {
				pendingLabel = value;
			} else if (upper.startsWith("ATTR_")) {
				pendingAttributes.add(name + ": " + value);
			} else if ("TBLFM".equals(upper)
					&& currentTable != null
					&& currentTable.getLastAttachedLine() + 1 == lineIndex) {
				// TBLFM attaches backward to the adjacent table; consecutive
				// lines chain (org concatenates multi-line formulas).
				currentTable.addFormula(value, lineIndex);
				return;
			} else {
				clearPendingAffiliation();
			}
			currentTable = null;
			return;
		}
		
		Matcher tableRow = TABLE_ROW.matcher(line);
		if (tableRow.matches()) {
			if (currentTable != null && currentTable.getLastRowLine() + 1 != lineIndex) {
				currentTable = null; // a TBLFM line broke the run of rows
			}
			if (currentTable == null) {
				currentTable = new OrgTable(
						pendingName, pendingCaption, pendingLabel,
						pendingAttributes, lineIndex, headingIndex);
				tables.add(currentTable);
				clearPendingAffiliation();
			}
			String rowText = tableRow.group(1);
			boolean separator = TABLE_SEPARATOR.matcher(line).matches();
			List<String> cells = new ArrayList<String>();
			for (String cell : rowText.split("\\|", -1)) {
				cells.add(cell.trim());
			}
			currentTable.addRow(new OrgTableRow(cells, separator, lineIndex));
			return;
		}
		currentTable = null;
		
		if (line.trim().isEmpty()) {
			clearPendingAffiliation(); // a blank line breaks adjacency
			return;
		}
		clearPendingAffiliation();
		
		if (currentHeading == null) {
			return;
		}
		
		if (isComment(line)) {
			return;
		}
		
		Matcher planningStart = PLANNING_START.matcher(line);
		if (planningStart.matches()) {
			Matcher planningMatch = PLANNING.matcher(line);
			while (planningMatch.find()) {
				currentHeading.addPlanning(new OrgPlanning(
						planningMatch.group(1),
						new OrgTimestamp(
								planningMatch.group(2),
								lineIndex,
								planningMatch.start(2))));
			}
			return;
		}
		
		Matcher drawerMatch = DRAWER.matcher(line);
		if (drawerMatch.matches()) {
			// A stray `:END:` with no open drawer does not open one either;
			// real org treats it as plain content.
			if (!"END".equalsIgnoreCase(drawerMatch.group(1))) {
				inDrawer = true;
				drawerName = drawerMatch.group(1);
				drawerLineIndex = lineIndex;
			}
			return;
		}
		
		extractInlineElements(currentHeading, line, lineIndex);
		currentHeading.addContentLine(lineIndex, line);
	}
	
	private void finish() {
		// Unclosed constructs are errors, but EOF leaves nothing further to
		// parse, so record and deliver the document; a caller-facing exit
		// code distinguishes this from clean input.
		if (inBlock) {
			diagnostics.add(new OrgDiagnostic(blockLineIndex,
					"unclosed block #+begin_" + blockName + " has no #+end_" + blockName,
					OrgDiagnostic.Severity.ERROR));
		}
		if (inDrawer) {
			diagnostics.add(new OrgDiagnostic(drawerLineIndex,
					unclosedDrawerMessage(drawerName), OrgDiagnostic.Severity.ERROR));
		}
		Set<String> keywords = todoDirectiveSeen
				? todoKeywords
				: new HashSet<String>(DEFAULT_TODO_KEYWORDS);
		for (OrgHeading heading : headings) {
			resolveKeywords(heading, keywords);
		}
		document = new OrgDocument(bom, headings, directives, tables, diagnostics);
	}
	
	private void clearPendingAffiliation() {
		pendingName = null;
		pendingCaption = null;
		pendingLabel = null;
		pendingAttributes.clear();
	}
	
	private static String unclosedDrawerMessage(String drawerName) {
		return "unclosed drawer :" + drawerName + ": has no :END:";
	}
	
	private static OrgHeading parseHeading(Matcher headingMatch, int lineIndex) {
		int level = headingMatch.group(1).length();
		String rest = headingMatch.group(2).trim();
		List<String> tags = new ArrayList<String>();
		
		Matcher tagMatch = TAGS.matcher(rest);
		if (tagMatch.find()
				&& (tagMatch.start() == 0
						|| Character.isWhitespace(rest.charAt(tagMatch.start() - 1)))) {
			String tagGroup = tagMatch.group(1);
			for (String tag : tagGroup.split(":")) {
				if (!tag.isEmpty()) {
					tags.add(tag);
				}
			}
			rest = rest.substring(0, tagMatch.start()).trim();
		}
		
		OrgHeading heading = new OrgHeading(level, rest, lineIndex);
		for (String tag : tags) {
			heading.addTag(tag);
		}
		extractInlineElements(heading, rest, lineIndex);
		return heading;
	}
	
	private static int firstWhitespace(String text) {
		for (int i = 0; i < text.length(); i++) {
			if (Character.isWhitespace(text.charAt(i))) {
				return i;
			}
		}
		return -1;
	}
	
	/** Adds the keywords of a TODO-style directive; returns false for other directives. */
	private static boolean updateTodoKeywords(
			String directiveName,
			String directiveValue,
			Set<String> todoKeywords
	) {
		String name = directiveName.toUpperCase(Locale.ROOT);
		if (!"TODO".equals(name) && !"SEQ_TODO".equals(name) && !"TYP_TODO".equals(name)) {
			return false;
		}
		for (String token : directiveValue.trim().split("\\s+")) {
			if (token.isEmpty() || "|".equals(token)) {
				continue;
			}
			int paren = token.indexOf('(');
			if (paren > 0) {
				token = token.substring(0, paren);
			}
			if (!token.isEmpty()) {
				todoKeywords.add(token);
			}
		}
		return true;
	}
	
	/**
	 * Takes the TODO keyword and priority cookie from the start of a heading's
	 * title. Done at end of input so that a file's keywords apply to the whole
	 * file, not just the headings after the directive.
	 */
	private static void resolveKeywords(OrgHeading heading, Set<String> todoKeywords) {
		String rest = heading.getTitle();
		int firstSpace = firstWhitespace(rest);
		String firstToken = firstSpace < 0 ? rest : rest.substring(0, firstSpace);
		if (todoKeywords.contains(firstToken)) {
			heading.setTodoKeyword(firstToken);
			rest = firstSpace < 0 ? "" : rest.substring(firstSpace).trim();
		}
		
		Matcher priorityMatch = PRIORITY.matcher(rest);
		if (priorityMatch.lookingAt()
				&& (priorityMatch.end() == rest.length()
						|| Character.isWhitespace(rest.charAt(priorityMatch.end())))) {
			heading.setPriority(priorityMatch.group(1));
			rest = rest.substring(priorityMatch.end()).trim();
		}
		heading.setTitle(rest);
	}
	
	private static boolean isComment(String line) {
		String trimmed = line.trim();
		return trimmed.startsWith("#") && !trimmed.startsWith("#+");
	}
	
	private static void extractInlineElements(OrgHeading heading, String line, int lineIndex) {
		Matcher linkMatcher = LINK.matcher(line);
		while (linkMatcher.find()) {
			heading.addLink(new OrgLink(
					linkMatcher.group(1),
					linkMatcher.group(2),
					lineIndex,
					linkMatcher.start()));
		}
		
		Matcher timestampMatcher = TIMESTAMP.matcher(line);
		while (timestampMatcher.find()) {
			heading.addTimestamp(new OrgTimestamp(
					timestampMatcher.group(1),
					lineIndex,
					timestampMatcher.start()));
		}
		
		Matcher checkboxMatcher = CHECKBOX.matcher(line);
		while (checkboxMatcher.find()) {
			heading.addCheckbox(new OrgCheckbox(
					checkboxState(checkboxMatcher.group(2)),
					lineIndex,
					checkboxMatcher.start(2)));
		}
	}
	
	private static String checkboxState(String marker) {
		if (" ".equals(marker)) {
			return "unchecked";
		}
		if ("-".equals(marker)) {
			return "partial";
		}
		return "checked";
	}
}
