package com.dalai.llama.preprod.invitation.controller;

import com.dalai.llama.preprod.invitation.dto.CardSongDtos.CardSongRequest;
import com.dalai.llama.preprod.invitation.dto.CardSongDtos.CardSongView;
import com.dalai.llama.preprod.invitation.service.CardSongService;
import com.dalai.llama.preprod.invitation.domain.MediaKind;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.BulkGuestsRequest;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.CsvGuestsRequest;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.EventRsvpSummary;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.GroupRequest;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.GuestRequest;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.GuestView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.CreateInvitationRequest;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.EventOrderRequest;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.EventRequest;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.EventView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.GroupView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.HandleCheckView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.InvitationSummaryView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.InvitationView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.MediaView;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.PublishRequest;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.UpdateInvitationRequest;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.PortraitJobView;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.PortraitRequest;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.VideoJobView;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.VideoRequest;
import com.dalai.llama.preprod.invitation.dto.WalletDtos.RechargeRequest;
import com.dalai.llama.preprod.invitation.dto.WalletDtos.WalletEntryView;
import com.dalai.llama.preprod.invitation.dto.WalletDtos.WalletView;
import com.dalai.llama.preprod.invitation.service.AccountService;
import com.dalai.llama.preprod.invitation.service.GuestService;
import com.dalai.llama.preprod.invitation.service.InvitationService;
import com.dalai.llama.preprod.invitation.service.MediaService;
import com.dalai.llama.preprod.invitation.service.PortraitService;
import com.dalai.llama.preprod.invitation.service.PublishService;
import com.dalai.llama.preprod.invitation.service.VideoService;
import com.dalai.llama.preprod.invitation.service.CardVideoService;
import com.dalai.llama.preprod.invitation.dto.CardVideoDtos;
import com.dalai.llama.preprod.invitation.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import com.dalai.llama.preprod.invitation.dto.MemberDtos.AddMemberRequest;
import com.dalai.llama.preprod.invitation.dto.MemberDtos.HandoverRequest;
import com.dalai.llama.preprod.invitation.service.MemberService;
import com.dalai.llama.preprod.invitation.service.PaymentFlow;
import com.dalai.llama.preprod.invitation.service.PaymentService;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.CardCheckoutRequest;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.CheckoutView;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.ConfirmRequest;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.PaymentResultView;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.WalletCheckoutRequest;
import com.dalai.llama.preprod.invitation.service.CreatorRequestService;
import com.dalai.llama.preprod.invitation.dto.CreatorRequestDtos.AskCreatorRequest;
import com.dalai.llama.preprod.invitation.dto.CreatorRequestDtos.CreatorRequestView;
import com.dalai.llama.preprod.invitation.dto.CreatorRequestDtos.OpenRequestView;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.AccountView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.ProfileRequest;
import com.dalai.llama.preprod.invitation.web.StudioCaller;
import com.dalai.llama.preprod.invitation.web.StudioCallerResolver;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/** The studio: everything a couple or their creator does to their invitations. Thin: the calling
 * account is resolved by {@link StudioCallerResolver} from the path it came in on (dalaillama.in's
 * studio session, or the creator app's Keycloak token as a creator or as a couple), then the
 * service takes over. */
@RestController
@RequestMapping({StudioCallerResolver.PUBLIC_BASE, StudioCallerResolver.CREATOR_BASE, StudioCallerResolver.COUPLE_BASE})
public class StudioController {

    private final AccountService accounts;
    private final InvitationService invitations;
    private final GuestService guests;
    private final MediaService media;
    private final PublishService publishing;
    private final PortraitService portraits;
    private final VideoService videos;
    private final CardVideoService cardVideos;
    private final CardSongService songs;
    private final WalletService wallet;
    private final MemberService members;
    private final CreatorRequestService creatorRequests;
    private final PaymentService payments;
    private final PaymentFlow paymentFlow;

    public StudioController(AccountService accounts, InvitationService invitations, GuestService guests, MediaService media,
                            PublishService publishing, PortraitService portraits, VideoService videos, WalletService wallet,
                            MemberService members, CreatorRequestService creatorRequests, PaymentService payments,
                            PaymentFlow paymentFlow, CardVideoService cardVideos, CardSongService songs) {
        this.cardVideos = cardVideos;
        this.songs = songs;
        this.members = members;
        this.payments = payments;
        this.paymentFlow = paymentFlow;
        this.creatorRequests = creatorRequests;
        this.accounts = accounts;
        this.invitations = invitations;
        this.guests = guests;
        this.media = media;
        this.publishing = publishing;
        this.portraits = portraits;
        this.videos = videos;
        this.wallet = wallet;
    }

    // ---- the calling account -------------------------------------------------------------------

    @GetMapping("/account")
    public ResponseEntity<AccountView> account(@StudioCaller UUID me) {
        return ResponseEntity.ok(accounts.view(me));
    }

    /** Phone for Razorpay and for creators to reach the couple; Keycloak sign-up doesn't ask for it. */
    @PutMapping("/account")
    public ResponseEntity<AccountView> updateAccount(@StudioCaller UUID me, @Valid @RequestBody ProfileRequest r) {
        return ResponseEntity.ok(accounts.updateProfile(me, r.name(), r.phone(), r.relation()));
    }

    // ---- invitations ---------------------------------------------------------------------------

    @PostMapping("/invitations")
    public ResponseEntity<InvitationView> create(@StudioCaller UUID me, @Valid @RequestBody CreateInvitationRequest r) {
        InvitationView created = invitations.create(me, r);
        if (r.via() == null) return ResponseEntity.ok(created);
        members.joinFromSharedLink(me, created.id(), r.via());
        return ResponseEntity.ok(invitations.get(me, created.id()));
    }

    @GetMapping("/invitations")
    public ResponseEntity<List<InvitationSummaryView>> list(@StudioCaller UUID me) {
        return ResponseEntity.ok(invitations.list(me));
    }

    @GetMapping("/invitations/{id}")
    public ResponseEntity<InvitationView> get(@StudioCaller UUID me, @PathVariable UUID id) {
        return ResponseEntity.ok(invitations.get(me, id));
    }

    @PutMapping("/invitations/{id}")
    public ResponseEntity<InvitationView> update(@StudioCaller UUID me, @PathVariable UUID id,
                                                 @Valid @RequestBody UpdateInvitationRequest r) {
        return ResponseEntity.ok(invitations.update(me, id, r));
    }

    @DeleteMapping("/invitations/{id}")
    public ResponseEntity<Void> delete(@StudioCaller UUID me, @PathVariable UUID id) {
        invitations.deleteDraft(me, id);
        return ResponseEntity.noContent().build();
    }

    // ---- events --------------------------------------------------------------------------------

    @PostMapping("/invitations/{id}/events")
    public ResponseEntity<EventView> addEvent(@StudioCaller UUID me, @PathVariable UUID id, @Valid @RequestBody EventRequest r) {
        return ResponseEntity.ok(invitations.addEvent(me, id, r));
    }

    @PutMapping("/invitations/{id}/events/order")
    public ResponseEntity<List<EventView>> reorderEvents(@StudioCaller UUID me, @PathVariable UUID id,
                                                         @Valid @RequestBody EventOrderRequest r) {
        return ResponseEntity.ok(invitations.reorderEvents(me, id, r.eventIds()));
    }

    @PutMapping("/invitations/{id}/events/{eventId}")
    public ResponseEntity<EventView> updateEvent(@StudioCaller UUID me, @PathVariable UUID id,
                                                 @PathVariable UUID eventId, @Valid @RequestBody EventRequest r) {
        return ResponseEntity.ok(invitations.updateEvent(me, id, eventId, r));
    }

    @DeleteMapping("/invitations/{id}/events/{eventId}")
    public ResponseEntity<Void> deleteEvent(@StudioCaller UUID me, @PathVariable UUID id, @PathVariable UUID eventId) {
        invitations.deleteEvent(me, id, eventId);
        return ResponseEntity.noContent().build();
    }

    // ---- guest groups and guests ---------------------------------------------------------------

    @PostMapping("/invitations/{id}/groups")
    public ResponseEntity<GroupView> createGroup(@StudioCaller UUID me, @PathVariable UUID id, @Valid @RequestBody GroupRequest r) {
        return ResponseEntity.ok(guests.createGroup(me, id, r));
    }

    @PutMapping("/invitations/{id}/groups/{groupId}")
    public ResponseEntity<GroupView> updateGroup(@StudioCaller UUID me, @PathVariable UUID id,
                                                 @PathVariable UUID groupId, @Valid @RequestBody GroupRequest r) {
        return ResponseEntity.ok(guests.updateGroup(me, id, groupId, r));
    }

    @DeleteMapping("/invitations/{id}/groups/{groupId}")
    public ResponseEntity<Void> deleteGroup(@StudioCaller UUID me, @PathVariable UUID id, @PathVariable UUID groupId) {
        guests.deleteGroup(me, id, groupId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/invitations/{id}/guests")
    public ResponseEntity<List<GuestView>> guests(@StudioCaller UUID me, @PathVariable UUID id) {
        return ResponseEntity.ok(guests.list(me, id));
    }

    @PostMapping("/invitations/{id}/guests")
    public ResponseEntity<List<GuestView>> addGuests(@StudioCaller UUID me, @PathVariable UUID id,
                                                     @Valid @RequestBody BulkGuestsRequest r) {
        return ResponseEntity.ok(guests.add(me, id, r.guests()));
    }

    @PostMapping("/invitations/{id}/guests/csv")
    public ResponseEntity<List<GuestView>> importGuests(@StudioCaller UUID me, @PathVariable UUID id,
                                                        @Valid @RequestBody CsvGuestsRequest r) {
        return ResponseEntity.ok(guests.importCsv(me, id, r.csv()));
    }

    @PutMapping("/invitations/{id}/guests/{guestId}")
    public ResponseEntity<GuestView> updateGuest(@StudioCaller UUID me, @PathVariable UUID id,
                                                 @PathVariable UUID guestId, @Valid @RequestBody GuestRequest r) {
        return ResponseEntity.ok(guests.update(me, id, guestId, r));
    }

    @DeleteMapping("/invitations/{id}/guests/{guestId}")
    public ResponseEntity<Void> deleteGuest(@StudioCaller UUID me, @PathVariable UUID id, @PathVariable UUID guestId) {
        guests.delete(me, id, guestId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/invitations/{id}/guests/{guestId}/sent")
    public ResponseEntity<GuestView> markSent(@StudioCaller UUID me, @PathVariable UUID id, @PathVariable UUID guestId) {
        return ResponseEntity.ok(guests.markSent(me, id, guestId));
    }

    // ---- who works on the card -------------------------------------------------------------------

    @PostMapping("/invitations/{id}/members")
    public ResponseEntity<InvitationView> addMember(@StudioCaller UUID me, @PathVariable UUID id,
                                                    @Valid @RequestBody AddMemberRequest r) {
        return ResponseEntity.ok(members.add(me, id, r));
    }

    @DeleteMapping("/invitations/{id}/members/{accountId}")
    public ResponseEntity<InvitationView> removeMember(@StudioCaller UUID me, @PathVariable UUID id,
                                                       @PathVariable UUID accountId) {
        return ResponseEntity.ok(members.remove(me, id, accountId));
    }

    @PostMapping("/invitations/{id}/creator-request")
    public ResponseEntity<CreatorRequestView> askCreator(@StudioCaller UUID me, @PathVariable UUID id,
                                                         @Valid @RequestBody AskCreatorRequest r) {
        return ResponseEntity.ok(creatorRequests.ask(me, id, r));
    }

    @GetMapping("/invitations/{id}/creator-request")
    public ResponseEntity<CreatorRequestView> creatorRequest(@StudioCaller UUID me, @PathVariable UUID id) {
        return creatorRequests.latest(me, id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @DeleteMapping("/invitations/{id}/creator-request")
    public ResponseEntity<Void> cancelCreatorRequest(@StudioCaller UUID me, @PathVariable UUID id) {
        creatorRequests.cancel(me, id);
        return ResponseEntity.noContent().build();
    }

    /** Creators (signed in from the creator app) see couples' open requests and take one. */
    @GetMapping("/creator/requests")
    public ResponseEntity<List<OpenRequestView>> openRequests(@StudioCaller UUID me) {
        return ResponseEntity.ok(creatorRequests.open(me));
    }

    @PostMapping("/creator/requests/{requestId}/take")
    public ResponseEntity<CreatorRequestView> takeRequest(@StudioCaller UUID me, @PathVariable UUID requestId) {
        return ResponseEntity.ok(creatorRequests.take(me, requestId));
    }

    @PostMapping("/invitations/{id}/handover")
    public ResponseEntity<InvitationView> handover(@StudioCaller UUID me, @PathVariable UUID id,
                                                   @Valid @RequestBody HandoverRequest r) {
        return ResponseEntity.ok(members.handover(me, id, r));
    }

    @GetMapping("/invitations/{id}/rsvps")
    public ResponseEntity<List<EventRsvpSummary>> rsvps(@StudioCaller UUID me, @PathVariable UUID id) {
        return ResponseEntity.ok(guests.summary(me, id));
    }

    @GetMapping(value = "/invitations/{id}/guests/export", produces = "text/csv")
    public ResponseEntity<String> export(@StudioCaller UUID me, @PathVariable UUID id) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"guests.csv\"")
                .contentType(new MediaType("text", "csv"))
                .body(guests.exportCsv(me, id));
    }

    // ---- photos --------------------------------------------------------------------------------

    @PostMapping(value = "/invitations/{id}/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<MediaView> upload(@StudioCaller UUID me, @PathVariable UUID id,
                                            @RequestParam MediaKind kind, @RequestParam("file") MultipartFile file,
                                            @RequestParam(required = false) String caption,
                                            @RequestParam(defaultValue = "false") boolean faceConsent) {
        return ResponseEntity.ok(media.upload(invitations.requireEditable(me, id).getId(), kind, file, caption, faceConsent));
    }

    @DeleteMapping("/invitations/{id}/media/{mediaId}")
    public ResponseEntity<Void> deleteMedia(@StudioCaller UUID me, @PathVariable UUID id, @PathVariable UUID mediaId) {
        media.delete(invitations.requireEditable(me, id).getId(), mediaId);
        return ResponseEntity.noContent().build();
    }

    // ---- music ---------------------------------------------------------------------------------

    @PostMapping(value = "/invitations/{id}/music", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<MediaView> uploadMusic(@StudioCaller UUID me, @PathVariable UUID id,
                                                 @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(media.uploadMusic(invitations.requireEditable(me, id).getId(), file));
    }

    @PostMapping("/invitations/{id}/music/import")
    public ResponseEntity<MediaView> importMusic(@StudioCaller UUID me, @PathVariable UUID id,
                                                 @Valid @RequestBody MusicImportRequest r) {
        return ResponseEntity.ok(media.importMusic(invitations.requireEditable(me, id).getId(), r.url()));
    }

    @DeleteMapping("/invitations/{id}/music")
    public ResponseEntity<Void> removeMusic(@StudioCaller UUID me, @PathVariable UUID id) {
        media.removeMusic(invitations.requireEditable(me, id).getId());
        return ResponseEntity.noContent().build();
    }

    /** An AI song (VIDEO_MUSIC plan): made in the background; poll the GET until it isn't MAKING. */
    @GetMapping("/invitations/{id}/music/ai")
    public ResponseEntity<CardSongView> song(@StudioCaller UUID me, @PathVariable UUID id) {
        return ResponseEntity.ok(songs.get(me, id));
    }

    @PostMapping("/invitations/{id}/music/ai")
    public ResponseEntity<CardSongView> makeSong(@StudioCaller UUID me, @PathVariable UUID id, @Valid @RequestBody CardSongRequest r) {
        return ResponseEntity.ok(songs.make(me, id, r.prompt()));
    }

    public record MusicImportRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 2000) String url) {}

    // ---- link and publishing -------------------------------------------------------------------

    @GetMapping("/invitations/{id}/handle-check")
    public ResponseEntity<HandleCheckView> checkHandle(@StudioCaller UUID me, @PathVariable UUID id,
                                                       @RequestParam String handle) {
        return ResponseEntity.ok(publishing.check(me, id, handle));
    }

    @PostMapping("/invitations/{id}/publish")
    public ResponseEntity<InvitationView> publish(@StudioCaller UUID me, @PathVariable UUID id,
                                                  @Valid @RequestBody PublishRequest r) {
        return ResponseEntity.ok(publishing.publish(me, id, r));
    }

    // ---- paying (Razorpay): the card, the guest upgrade, extensions, wallet top-ups --------------

    @PostMapping("/invitations/{id}/checkout")
    public ResponseEntity<CheckoutView> checkout(@StudioCaller UUID me, @PathVariable UUID id,
                                                 @Valid @RequestBody CardCheckoutRequest r) {
        return ResponseEntity.ok(payments.checkoutCard(me, id, r));
    }

    @PostMapping("/wallet/checkout")
    public ResponseEntity<CheckoutView> walletCheckout(@StudioCaller UUID me, @Valid @RequestBody WalletCheckoutRequest r) {
        return ResponseEntity.ok(payments.checkoutWallet(me, r.amountPaise()));
    }

    @PostMapping("/payments/{paymentId}/confirm")
    public ResponseEntity<PaymentResultView> confirmPayment(@StudioCaller UUID me, @PathVariable UUID paymentId,
                                                            @Valid @RequestBody ConfirmRequest r) {
        return ResponseEntity.ok(paymentFlow.confirm(me, paymentId, r.gatewayPaymentId(), r.signature()));
    }

    /** Checks with Razorpay: for when checkout closed before it could confirm. */
    @GetMapping("/payments/{paymentId}")
    public ResponseEntity<PaymentResultView> payment(@StudioCaller UUID me, @PathVariable UUID paymentId) {
        return ResponseEntity.ok(paymentFlow.refresh(me, paymentId));
    }

    // ---- AI portraits and videos ---------------------------------------------------------------

    @PostMapping("/invitations/{id}/portraits")
    public ResponseEntity<PortraitJobView> portraits(@StudioCaller UUID me, @PathVariable UUID id,
                                                     @Valid @RequestBody PortraitRequest r) {
        return ResponseEntity.accepted().body(portraits.start(me, id, r));
    }

    @GetMapping("/invitations/{id}/portraits")
    public ResponseEntity<List<PortraitJobView>> portraitJobs(@StudioCaller UUID me, @PathVariable UUID id) {
        return ResponseEntity.ok(portraits.list(me, id));
    }

    @PostMapping("/invitations/{id}/videos")
    public ResponseEntity<VideoJobView> video(@StudioCaller UUID me, @PathVariable UUID id,
                                              @Valid @RequestBody VideoRequest r) {
        return ResponseEntity.accepted().body(videos.order(me, id, r));
    }

    @GetMapping("/invitations/{id}/videos")
    public ResponseEntity<List<VideoJobView>> videoJobs(@StudioCaller UUID me, @PathVariable UUID id) {
        return ResponseEntity.ok(videos.list(me, id));
    }

    // ---- the card as a video -------------------------------------------------------------------

    @GetMapping("/invitations/{id}/card-video")
    public ResponseEntity<CardVideoDtos.CardVideoView> cardVideo(@StudioCaller UUID me, @PathVariable UUID id) {
        return ResponseEntity.ok(cardVideos.open(me, id));
    }

    @PutMapping("/invitations/{id}/card-video")
    public ResponseEntity<CardVideoDtos.CardVideoView> saveCardVideo(@StudioCaller UUID me, @PathVariable UUID id,
                                                                    @Valid @RequestBody CardVideoDtos.CaptionsRequest r) {
        return ResponseEntity.ok(cardVideos.saveCaptions(me, id, r.captions()));
    }

    @PostMapping("/invitations/{id}/card-video/render")
    public ResponseEntity<CardVideoDtos.CardVideoView> makeCardVideo(@StudioCaller UUID me, @PathVariable UUID id,
                                                                    @Valid @RequestBody(required = false) CardVideoDtos.RenderRequest r) {
        return ResponseEntity.accepted().body(cardVideos.render(me, id, r == null ? null : r.notifyEmail()));
    }

    // ---- wallet --------------------------------------------------------------------------------

    @GetMapping("/wallet")
    public ResponseEntity<WalletView> wallet(@StudioCaller UUID me) {
        return ResponseEntity.ok(wallet.view(me));
    }

    @PostMapping("/wallet/recharges")
    public ResponseEntity<WalletEntryView> recharge(@StudioCaller UUID me, @Valid @RequestBody RechargeRequest r) {
        return ResponseEntity.ok(wallet.requestRecharge(me, r));
    }
}
