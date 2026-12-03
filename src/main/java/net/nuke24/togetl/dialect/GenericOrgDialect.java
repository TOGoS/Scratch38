package net.nuke24.togetl.dialect;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.SourceDocument;
import net.nuke24.togetl.etl.SourceProvenance;
import net.nuke24.togetl.org.OrgCheckbox;
import net.nuke24.togetl.org.OrgDirective;
import net.nuke24.togetl.org.OrgDocument;
import net.nuke24.togetl.org.OrgHeading;
import net.nuke24.togetl.org.OrgLink;
import net.nuke24.togetl.org.OrgPlanning;
import net.nuke24.togetl.org.OrgProperty;
import net.nuke24.togetl.org.OrgTable;
import net.nuke24.togetl.org.OrgTableRow;
import net.nuke24.togetl.org.OrgTimestamp;
import net.nuke24.togetl.rdf.BlankNode;
import net.nuke24.togetl.rdf.IRI;
import net.nuke24.togetl.rdf.Literal;
import net.nuke24.togetl.rdf.Location;
import net.nuke24.togetl.rdf.Node;
import net.nuke24.togetl.rdf.StatementConsumer;

/**
 * Structural Org dialect (S36CR-42): every heading, drawer property,
 * planning line, table/row/cell, checkbox, link, timestamp and #+ directive
 * becomes statements in the togetl:org: namespace; section body text is
 * carried verbatim as an org:body literal (media type text/org). Nothing is
 * dropped, mirroring the philosophy of {@link GenericTEFDialect} for TEF.
 *
 * <p>Node identity follows the tefEntryIri convention: documentIri plus an
 * "#org-heading-N" / "#org-table-N" fragment, so re-imports are idempotent.
 * Blank nodes label sub-structures (properties, rows, cells...).
 *
 * <p>The stable document node (source-file entity, S36CR-026) anchors
 * top-level tables/directives; per-heading affiliation uses the heading's
 * stored parser index.</p>
 */
public final class GenericOrgDialect implements OrgDialect {
	public static final String NAME = "generic-org";
	
	@Override
	public String getName() {
		return NAME;
	}
	
	@Override
	public long map(
			OrgDocument document,
			SourceDocument source,
			SourceProvenance provenance,
			StatementConsumer out,
			ImportReport report
	) throws IOException {
		DialectSupport.emitDocumentMetadata(source, provenance, out, getName());
		String docHash = net.nuke24.togetl.ident.Identifiers.documentHash(source.getDocumentIri());
		List<OrgHeading> headings = document.getHeadings();
		IRI documentIri = IRI.of(source.getDocumentIri());
		IRI documentImport = IRI.of(source.getDocumentImportIri());
		
		// Headings: structural parent chain by level.
		List<IRI> headingIris = new ArrayList<IRI>();
		for (int i = 0; i < headings.size(); i++) {
			headingIris.add(IRI.of(source.getDocumentIri() + "#org-heading-" + i));
		}
		
		int[] parentStackLevel = new int[headings.size()];
		IRI[] parentStack = new IRI[headings.size()];
		int stackTop = -1;
		for (int i = 0; i < headings.size(); i++) {
			OrgHeading heading = headings.get(i);
			IRI h = headingIris.get(i);
			Location at = Location.at(heading.getLine(), 1);
			
			DialectSupport.emit(source, out, at, h, Namespaces.RDF_TYPE, Namespaces.org("Heading"));
			DialectSupport.emit(source, out, at, h, Namespaces.org("level"),
					Literal.of(Integer.toString(heading.getLevel()), Namespaces.XSD_INTEGER));
			DialectSupport.emit(source, out, at, h, Namespaces.org("title"), Literal.of(heading.getTitle()));
			if (heading.getTodoKeyword() != null) {
				DialectSupport.emit(source, out, at, h, Namespaces.org("todoKeyword"),
						Literal.of(heading.getTodoKeyword()));
			}
			if (heading.getPriority() != null) {
				DialectSupport.emit(source, out, at, h, Namespaces.org("priority"),
						Literal.of(heading.getPriority()));
			}
			if (heading.getCustomId() != null) {
				DialectSupport.emit(source, out, at, h, Namespaces.org("customId"),
						Literal.of(heading.getCustomId()));
			}
			for (String tag : heading.getTags()) {
				DialectSupport.emit(source, out, at, h, Namespaces.org("tag"), Literal.of(tag));
			}
			if (!heading.getContentLines().isEmpty()) {
				DialectSupport.emit(source, out, Location.at(heading.getFirstContentLine(), 1),
						h, Namespaces.org("body"),
						Literal.of(heading.getContentText(), null, "text/org"));
			}
			
			// Nesting: persistent stack of open heading levels; pop to the
			// nearest ancestor whose level is strictly smaller.
			while (stackTop >= 0 && parentStackLevel[stackTop] >= heading.getLevel()) {
				stackTop--;
			}
			if (stackTop >= 0) {
				DialectSupport.emit(source, out, at, parentStack[stackTop],
						Namespaces.org("subHeading"), h);
			} else {
				DialectSupport.emit(source, out, at, documentImport, Namespaces.org("topHeading"), h);
			}
			stackTop++;
			parentStack[stackTop] = h;
			parentStackLevel[stackTop] = heading.getLevel();
			
			// Drawer properties.
			int propertyIndex = 0;
			for (OrgProperty property : heading.getProperties()) {
				Node prop = BlankNode.of("org-prop-" + docHash + "-" + i + "-" + propertyIndex++);
				Location loc = Location.at(property.getLine(), property.getColumn());
				DialectSupport.emit(source, out, loc, h, Namespaces.org("hasProperty"), prop);
				DialectSupport.emit(source, out, loc, prop, Namespaces.RDF_TYPE, Namespaces.org("Property"));
				DialectSupport.emit(source, out, loc, prop, Namespaces.org("name"), Literal.of(property.getKey()));
				DialectSupport.emit(source, out, loc, prop, Namespaces.org("value"), Literal.of(property.getValue()));
			}
			for (OrgPlanning planning : heading.getPlanning()) {
				Node node = BlankNode.of("org-planning-" + docHash + "-" + i);
				Location loc = planning.getTimestamp() == null
						? at : Location.at(planning.getTimestamp().getLine(), 1);
				DialectSupport.emit(source, out, loc, h, Namespaces.org("hasPlanning"), node);
				DialectSupport.emit(source, out, loc, node, Namespaces.RDF_TYPE, Namespaces.org("Planning"));
				DialectSupport.emit(source, out, loc, node, Namespaces.org("keyword"),
						Literal.of(planning.getKeyword()));
				if (planning.getTimestamp() != null) {
					DialectSupport.emit(source, out, loc, node, Namespaces.org("timestamp"),
							Literal.of(planning.getTimestamp().getText()));
				}
			}
			for (OrgLink link : heading.getLinks()) {
				Node node = BlankNode.of("org-link-" + docHash + "-" + i + "-" + link.getLine());
				Location loc = Location.at(link.getLine(), link.getColumn());
				DialectSupport.emit(source, out, loc, h, Namespaces.org("hasLink"), node);
				DialectSupport.emit(source, out, loc, node, Namespaces.RDF_TYPE, Namespaces.org("Link"));
				DialectSupport.emit(source, out, loc, node, Namespaces.org("target"), Literal.of(link.getTarget()));
				if (link.getLabel() != null) {
					DialectSupport.emit(source, out, loc, node, Namespaces.org("linkLabel"),
							Literal.of(link.getLabel()));
				}
			}
			for (OrgTimestamp timestamp : heading.getTimestamps()) {
				Node node = BlankNode.of("org-ts-" + docHash + "-" + i + "-" + timestamp.getLine());
				Location loc = Location.at(timestamp.getLine(), timestamp.getColumn());
				DialectSupport.emit(source, out, loc, h, Namespaces.org("hasTimestamp"), node);
				DialectSupport.emit(source, out, loc, node, Namespaces.RDF_TYPE, Namespaces.org("Timestamp"));
				DialectSupport.emit(source, out, loc, node, Namespaces.org("text"),
						Literal.of(timestamp.getText()));
			}
			for (OrgCheckbox checkbox : heading.getCheckboxes()) {
				Node node = BlankNode.of("org-cb-" + docHash + "-" + i + "-" + checkbox.getLine());
				Location loc = Location.at(checkbox.getLine(), checkbox.getColumn());
				DialectSupport.emit(source, out, loc, h, Namespaces.org("hasCheckbox"), node);
				DialectSupport.emit(source, out, loc, node, Namespaces.RDF_TYPE, Namespaces.org("Checkbox"));
				DialectSupport.emit(source, out, loc, node, Namespaces.org("state"),
						Literal.of(checkbox.getState()));
			}
		}
		
		// Tables, affiliated by stored heading index (-1 = document level).
		int tableIndex = 0;
		for (OrgTable table : document.getTables()) {
			IRI anchor = table.getHeadingIndex() >= 0 && table.getHeadingIndex() < headingIris.size()
					? headingIris.get(table.getHeadingIndex())
					: documentImport;
			IRI t = IRI.of(source.getDocumentIri() + "#org-table-" + tableIndex);
			Location at = Location.at(table.getLine(), 1);
			DialectSupport.emit(source, out, at, anchor, Namespaces.org("hasTable"), t);
			DialectSupport.emit(source, out, at, t, Namespaces.RDF_TYPE, Namespaces.org("Table"));
			if (table.getName() != null) {
				DialectSupport.emit(source, out, at, t, Namespaces.org("name"), Literal.of(table.getName()));
			}
			if (table.getCaption() != null) {
				DialectSupport.emit(source, out, at, t, Namespaces.org("caption"), Literal.of(table.getCaption()));
			}
			if (table.getLabel() != null) {
				DialectSupport.emit(source, out, at, t, Namespaces.org("label"), Literal.of(table.getLabel()));
			}
			for (String attribute : table.getAttributes()) {
				DialectSupport.emit(source, out, at, t, Namespaces.org("attribute"), Literal.of(attribute));
			}
			for (String formula : table.getFormulas()) {
				DialectSupport.emit(source, out, at, t, Namespaces.org("formula"), Literal.of(formula));
			}
			int rowIndex = 0;
			for (OrgTableRow row : table.getRows()) {
				Node r = BlankNode.of("org-row-" + docHash + "-" + tableIndex + "-" + rowIndex);
				Location rl = Location.at(row.getLine(), 1);
				DialectSupport.emit(source, out, rl, t, Namespaces.org("row"), r);
				DialectSupport.emit(source, out, rl, r, Namespaces.RDF_TYPE, Namespaces.org("Row"));
				DialectSupport.emit(source, out, rl, r, Namespaces.org("separator"),
						Literal.of(row.isSeparator() ? "true" : "false", Namespaces.XSD_BOOLEAN));
				for (int c = 0; c < row.getCellCount(); c++) {
					Node cell = BlankNode.of("org-cell-" + docHash + "-" + tableIndex + "-" + rowIndex + "-" + c);
					DialectSupport.emit(source, out, rl, r, Namespaces.org("cell"), cell);
					DialectSupport.emit(source, out, rl, cell, Namespaces.RDF_TYPE, Namespaces.org("Cell"));
					DialectSupport.emit(source, out, rl, cell, Namespaces.org("index"),
							Literal.of(Integer.toString(c), Namespaces.XSD_INTEGER));
					DialectSupport.emit(source, out, rl, cell, Namespaces.org("text"),
							Literal.of(row.getCell(c)));
				}
				rowIndex++;
			}
			tableIndex++;
		}
		
		// Directives (file-level + per-heading #+KEY lines).
		for (OrgDirective directive : document.getDirectives()) {
			IRI anchor = directive.getHeadingIndex() >= 0 && directive.getHeadingIndex() < headingIris.size()
					? headingIris.get(directive.getHeadingIndex())
					: documentImport;
			Node node = BlankNode.of("org-directive-" + docHash + "-" + directive.getLine() + "-"
					+ directive.getName());
			Location at = Location.at(directive.getLine(), directive.getColumn());
			DialectSupport.emit(source, out, at, anchor, Namespaces.org("hasDirective"), node);
			DialectSupport.emit(source, out, at, node, Namespaces.RDF_TYPE, Namespaces.org("Directive"));
			DialectSupport.emit(source, out, at, node, Namespaces.org("name"), Literal.of(directive.getName()));
			DialectSupport.emit(source, out, at, node, Namespaces.org("value"), Literal.of(directive.getValue()));
		}
		return headings.size() + document.getTables().size();
	}
}
