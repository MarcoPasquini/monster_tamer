import { UserRound } from "lucide-react";
import type { AvatarOption } from "@/features/player/domain/model/player-profile";

interface PlayerAvatarProps {
	avatar: AvatarOption | null;
	name: string;
	className?: string;
}

export function PlayerAvatar({
	avatar,
	name,
	className = "size-12",
}: PlayerAvatarProps) {
	return avatar ? (
		<img
			src={avatar.imageUrl}
			alt={`${name} avatar`}
			className={`${className} shrink-0 border object-cover`}
		/>
	) : (
		<span
			className={`${className} flex shrink-0 items-center justify-center border bg-secondary`}
			role="img"
			aria-label="No avatar selected"
		>
			<UserRound
				className="size-1/2 text-muted-foreground"
				aria-hidden="true"
			/>
		</span>
	);
}
