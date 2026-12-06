export function noModifiers(operation: string, modifiers: string[]): void {
	if (modifiers.length > 0) {
		throw new Error(
			`${operation} takes no modifiers, got ${modifiers.join("/")}`,
		);
	}
}

export function requiredParam(
	operation: string,
	params: ReadonlyMap<string, string>,
	name: string,
): string {
	const value = params.get(name);
	if (value === undefined) {
		throw new Error(`${operation} needs a ${name}`);
	}
	return value;
}

/** Parses a named parameter that must be a finite number, optionally an integer or positive. */
export function requiredNumberParam(
	operation: string,
	params: ReadonlyMap<string, string>,
	name: string,
	options: { integer?: boolean; positive?: boolean } = {},
): number {
	const text = requiredParam(operation, params, name);
	const value = Number(text);
	if (text.trim() === "" || !Number.isFinite(value)) {
		throw new Error(`${operation} ${name} must be a number, got ${text}`);
	}
	if (options.integer && !Number.isInteger(value)) {
		throw new Error(`${operation} ${name} must be an integer, got ${text}`);
	}
	if (options.positive && value <= 0) {
		throw new Error(`${operation} ${name} must be positive, got ${text}`);
	}
	return value;
}
