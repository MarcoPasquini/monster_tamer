import { Button as ButtonPrimitive } from "@base-ui/react/button";
import { cva, type VariantProps } from "class-variance-authority";
import { cn } from "cn";

const buttonVariants = cva(
	"group/button inline-flex shrink-0 cursor-pointer items-center justify-center rounded-none border border-transparent bg-clip-padding text-[0.6875rem] font-medium whitespace-nowrap uppercase tracking-[0.14em] transition-colors outline-none select-none focus-visible:border-ring focus-visible:ring-1 focus-visible:ring-ring active:not-aria-[haspopup]:translate-y-px disabled:pointer-events-none disabled:cursor-not-allowed disabled:opacity-40 aria-invalid:border-destructive aria-invalid:ring-1 aria-invalid:ring-destructive/20 [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-4",
	{
		variants: {
			variant: {
				default: "bg-primary text-primary-foreground hover:bg-primary/85",
				outline:
					"border-foreground/25 bg-background hover:border-primary hover:bg-primary hover:text-primary-foreground",
				secondary:
					"bg-secondary text-secondary-foreground hover:bg-primary hover:text-primary-foreground",
				ghost:
					"text-muted-foreground underline-offset-4 hover:bg-transparent hover:text-foreground hover:underline",
				destructive:
					"border-destructive/30 bg-transparent text-destructive hover:bg-destructive hover:text-primary-foreground",
				link: "h-auto px-0 text-primary underline-offset-4 hover:underline",
			},
			size: {
				default: "h-11 gap-2 px-5",
				xs: "h-7 gap-1 px-2 text-[0.625rem]",
				sm: "h-9 gap-1.5 px-3",
				lg: "h-12 gap-2 px-6",
				icon: "size-11 px-0",
				"icon-xs": "size-7 px-0",
				"icon-sm": "size-9 px-0",
				"icon-lg": "size-12 px-0",
			},
		},
		defaultVariants: {
			variant: "default",
			size: "default",
		},
	},
);

function Button({
	className,
	variant = "default",
	size = "default",
	...props
}: ButtonPrimitive.Props & VariantProps<typeof buttonVariants>) {
	return (
		<ButtonPrimitive
			data-slot="button"
			className={cn(buttonVariants({ variant, size, className }))}
			{...props}
		/>
	);
}

export { Button, buttonVariants };
