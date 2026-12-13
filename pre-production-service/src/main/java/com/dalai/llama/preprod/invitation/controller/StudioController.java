package com.dalai.llama.preprod.invitation.controller;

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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

import static com.dalai.llama.preprod.invitation.controller.InviteAuthController.SESSION_HEADER;

/** The couple's studio: everything they do to their own invitations. Thin: resolve the account
 * from the session header, hand over to the service. */
@RestController
@RequestMapping("/v1/public/invites/studio")
public class StudioController {

    private final AccountService accounts;
    private final InvitationService invitations;
    private final GuestService guests;
    private final MediaService media;
    private final PublishService publishing;
    private final PortraitService portraits;
    private final VideoService videos;
    private final WalletService wallet;
    private final MemberService members;
    private final CreatorRequestService creatorRequests;
    private final PaymentService payments;
    private final PaymentFlow paymentFlow;

    public StudioController(AccountService accounts, InvitationService invitations, GuestService guests, MediaService media,
                            PublishService publishing, PortraitService portraits, VideoService videos, WalletService wallet,
                            MemberService members, CreatorRequestService creatorRequests, PaymentService payments,
                            PaymentFlow paymentFlow) {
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

    private UUID me(String session) {
        return accounts.requireAccount(session).getId();
    }

    // ---- invitations ---------------------------------------------------------------------------

    @PostMapping("/invitations")
    public ResponseEntity<InvitationView> create(@RequestHeader(SESSION_HEADER) String s, @Valid @RequestBody CreateInvitationRequest r) {
        UUID me = me(s);
        InvitationView created = invitations.create(me, r);
        if (r.via() == null) return ResponseEntity.ok(created);
        members.joinFromSharedLink(me, created.id(), r.via());
        return ResponseEntity.ok(invitations.get(me, created.id()));
    }

    @GetMapping("/invitations")
    public ResponseEntity<List<InvitationSummaryView>> list(@RequestHeader(SESSION_HEADER) String s) {
        return ResponseEntity.ok(invitations.list(me(s)));
    }

    @GetMapping("/invitations/{id}")
    public ResponseEntity<InvitationView> get(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id) {
        return ResponseEntity.ok(invitations.get(me(s), id));
    }

    @PutMapping("/invitations/{id}")
    public ResponseEntity<InvitationView> update(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                 @Valid @RequestBody UpdateInvitationRequest r) {
        return ResponseEntity.ok(invitations.update(me(s), id, r));
    }

    @DeleteMapping("/invitations/{id}")
    public ResponseEntity<Void> delete(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id) {
        invitations.deleteDraft(me(s), id);
        return ResponseEntity.noContent().build();
    }

    // ---- events --------------------------------------------------------------------------------

    @PostMapping("/invitations/{id}/events")
    public ResponseEntity<EventView> addEvent(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id, @Valid @RequestBody EventRequest r) {
        return ResponseEntity.ok(invitations.addEvent(me(s), id, r));
    }

    @PutMapping("/invitations/{id}/events/order")
    public ResponseEntity<List<EventView>> reorderEvents(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                         @Valid @RequestBody EventOrderRequest r) {
        return ResponseEntity.ok(invitations.reorderEvents(me(s), id, r.eventIds()));
    }

    @PutMapping("/invitations/{id}/events/{eventId}")
    public ResponseEntity<EventView> updateEvent(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                 @PathVariable UUID eventId, @Valid @RequestBody EventRequest r) {
        return ResponseEntity.ok(invitations.updateEvent(me(s), id, eventId, r));
    }

    @DeleteMapping("/invitations/{id}/events/{eventId}")
    public ResponseEntity<Void> deleteEvent(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id, @PathVariable UUID eventId) {
        invitations.deleteEvent(me(s), id, eventId);
        return ResponseEntity.noContent().build();
    }

    // ---- guest groups and guests ---------------------------------------------------------------

    @PostMapping("/invitations/{id}/groups")
    public ResponseEntity<GroupView> createGroup(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id, @Valid @RequestBody GroupRequest r) {
        return ResponseEntity.ok(guests.createGroup(me(s), id, r));
    }

    @PutMapping("/invitations/{id}/groups/{groupId}")
    public ResponseEntity<GroupView> updateGroup(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                 @PathVariable UUID groupId, @Valid @RequestBody GroupRequest r) {
        return ResponseEntity.ok(guests.updateGroup(me(s), id, groupId, r));
    }

    @DeleteMapping("/invitations/{id}/groups/{groupId}")
    public ResponseEntity<Void> deleteGroup(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id, @PathVariable UUID groupId) {
        guests.deleteGroup(me(s), id, groupId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/invitations/{id}/guests")
    public ResponseEntity<List<GuestView>> guests(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id) {
        return ResponseEntity.ok(guests.list(me(s), id));
    }

    @PostMapping("/invitations/{id}/guests")
    public ResponseEntity<List<GuestView>> addGuests(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                     @Valid @RequestBody BulkGuestsRequest r) {
        return ResponseEntity.ok(guests.add(me(s), id, r.guests()));
    }

    @PostMapping("/invitations/{id}/guests/csv")
    public ResponseEntity<List<GuestView>> importGuests(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                        @Valid @RequestBody CsvGuestsRequest r) {
        return ResponseEntity.ok(guests.importCsv(me(s), id, r.csv()));
    }

    @PutMapping("/invitations/{id}/guests/{guestId}")
    public ResponseEntity<GuestView> updateGuest(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                 @PathVariable UUID guestId, @Valid @RequestBody GuestRequest r) {
        return ResponseEntity.ok(guests.update(me(s), id, guestId, r));
    }

    @DeleteMapping("/invitations/{id}/guests/{guestId}")
    public ResponseEntity<Void> deleteGuest(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id, @PathVariable UUID guestId) {
        guests.delete(me(s), id, guestId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/invitations/{id}/guests/{guestId}/sent")
    public ResponseEntity<GuestView> markSent(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id, @PathVariable UUID guestId) {
        return ResponseEntity.ok(guests.markSent(me(s), id, guestId));
    }

    // ---- who works on the card -------------------------------------------------------------------

    @PostMapping("/invitations/{id}/members")
    public ResponseEntity<InvitationView> addMember(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                    @Valid @RequestBody AddMemberRequest r) {
        return ResponseEntity.ok(members.add(me(s), id, r));
    }

    @DeleteMapping("/invitations/{id}/members/{accountId}")
    public ResponseEntity<InvitationView> removeMember(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                       @PathVariable UUID accountId) {
        return ResponseEntity.ok(members.remove(me(s), id, accountId));
    }

    @PostMapping("/invitations/{id}/creator-request")
    public ResponseEntity<CreatorRequestView> askCreator(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                         @Valid @RequestBody AskCreatorRequest r) {
        return ResponseEntity.ok(creatorRequests.ask(me(s), id, r));
    }

    @GetMapping("/invitations/{id}/creator-request")
    public ResponseEntity<CreatorRequestView> creatorRequest(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id) {
        return creatorRequests.latest(me(s), id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @DeleteMapping("/invitations/{id}/creator-request")
    public ResponseEntity<Void> cancelCreatorRequest(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id) {
        creatorRequests.cancel(me(s), id);
        return ResponseEntity.noContent().build();
    }

    /** Creators (signed in from the creator app) see couples' open requests and take one. */
    @GetMapping("/creator/requests")
    public ResponseEntity<List<OpenRequestView>> openRequests(@RequestHeader(SESSION_HEADER) String s) {
        return ResponseEntity.ok(creatorRequests.open(me(s)));
    }

    @PostMapping("/creator/requests/{requestId}/take")
    public ResponseEntity<CreatorRequestView> takeRequest(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID requestId) {
        return ResponseEntity.ok(creatorRequests.take(me(s), requestId));
    }

    @PostMapping("/invitations/{id}/handover")
    public ResponseEntity<InvitationView> handover(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                   @Valid @RequestBody HandoverRequest r) {
        return ResponseEntity.ok(members.handover(me(s), id, r));
    }

    @GetMapping("/invitations/{id}/rsvps")
    public ResponseEntity<List<EventRsvpSummary>> rsvps(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id) {
        return ResponseEntity.ok(guests.summary(me(s), id));
    }

    @GetMapping(value = "/invitations/{id}/guests/export", produces = "text/csv")
    public ResponseEntity<String> export(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"guests.csv\"")
                .contentType(new MediaType("text", "csv"))
                .body(guests.exportCsv(me(s), id));
    }

    // ---- photos --------------------------------------------------------------------------------

    @PostMapping(value = "/invitations/{id}/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<MediaView> upload(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                            @RequestParam MediaKind kind, @RequestParam("file") MultipartFile file,
                                            @RequestParam(required = false) String caption,
                                            @RequestParam(defaultValue = "false") boolean faceConsent) {
        return ResponseEntity.ok(media.upload(invitations.requireEditable(me(s), id).getId(), kind, file, caption, faceConsent));
    }

    @DeleteMapping("/invitations/{id}/media/{mediaId}")
    public ResponseEntity<Void> deleteMedia(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id, @PathVariable UUID mediaId) {
        media.delete(invitations.requireEditable(me(s), id).getId(), mediaId);
        return ResponseEntity.noContent().build();
    }

    // ---- music ---------------------------------------------------------------------------------

    @PostMapping(value = "/invitations/{id}/music", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<MediaView> uploadMusic(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                 @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(media.uploadMusic(invitations.requireEditable(me(s), id).getId(), file));
    }

    @PostMapping("/invitations/{id}/music/import")
    public ResponseEntity<MediaView> importMusic(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                 @Valid @RequestBody MusicImportRequest r) {
        return ResponseEntity.ok(media.importMusic(invitations.requireEditable(me(s), id).getId(), r.url()));
    }

    @DeleteMapping("/invitations/{id}/music")
    public ResponseEntity<Void> removeMusic(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id) {
        media.removeMusic(invitations.requireEditable(me(s), id).getId());
        return ResponseEntity.noContent().build();
    }

    public record MusicImportRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 2000) String url) {}

    // ---- link and publishing -------------------------------------------------------------------

    @GetMapping("/invitations/{id}/handle-check")
    public ResponseEntity<HandleCheckView> checkHandle(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                       @RequestParam String handle) {
        return ResponseEntity.ok(publishing.check(me(s), id, handle));
    }

    @PostMapping("/invitations/{id}/publish")
    public ResponseEntity<InvitationView> publish(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                  @Valid @RequestBody PublishRequest r) {
        return ResponseEntity.ok(publishing.publish(me(s), id, r));
    }

    // ---- paying (Razorpay): the card, the guest upgrade, extensions, wallet top-ups --------------

    @PostMapping("/invitations/{id}/checkout")
    public ResponseEntity<CheckoutView> checkout(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                 @Valid @RequestBody CardCheckoutRequest r) {
        return ResponseEntity.ok(payments.checkoutCard(me(s), id, r));
    }

    @PostMapping("/wallet/checkout")
    public ResponseEntity<CheckoutView> walletCheckout(@RequestHeader(SESSION_HEADER) String s, @Valid @RequestBody WalletCheckoutRequest r) {
        return ResponseEntity.ok(payments.checkoutWallet(me(s), r.amountPaise()));
    }

    @PostMapping("/payments/{paymentId}/confirm")
    public ResponseEntity<PaymentResultView> confirmPayment(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID paymentId,
                                                            @Valid @RequestBody ConfirmRequest r) {
        return ResponseEntity.ok(paymentFlow.confirm(me(s), paymentId, r.gatewayPaymentId(), r.signature()));
    }

    /** Checks with Razorpay: for when checkout closed before it could confirm. */
    @GetMapping("/payments/{paymentId}")
    public ResponseEntity<PaymentResultView> payment(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID paymentId) {
        return ResponseEntity.ok(paymentFlow.refresh(me(s), paymentId));
    }

    // ---- AI portraits and videos ---------------------------------------------------------------

    @PostMapping("/invitations/{id}/portraits")
    public ResponseEntity<PortraitJobView> portraits(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                                     @Valid @RequestBody PortraitRequest r) {
        return ResponseEntity.accepted().body(portraits.start(me(s), id, r));
    }

    @GetMapping("/invitations/{id}/portraits")
    public ResponseEntity<List<PortraitJobView>> portraitJobs(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id) {
        return ResponseEntity.ok(portraits.list(me(s), id));
    }

    @PostMapping("/invitations/{id}/videos")
    public ResponseEntity<VideoJobView> video(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id,
                                              @Valid @RequestBody VideoRequest r) {
        return ResponseEntity.accepted().body(videos.order(me(s), id, r));
    }

    @GetMapping("/invitations/{id}/videos")
    public ResponseEntity<List<VideoJobView>> videoJobs(@RequestHeader(SESSION_HEADER) String s, @PathVariable UUID id) {
        return ResponseEntity.ok(videos.list(me(s), id));
    }

    // ---- wallet --------------------------------------------------------------------------------

    @GetMapping("/wallet")
    public ResponseEntity<WalletView> wallet(@RequestHeader(SESSION_HEADER) String s) {
        return ResponseEntity.ok(wallet.view(me(s)));
    }

    @PostMapping("/wallet/recharges")
    public ResponseEntity<WalletEntryView> recharge(@RequestHeader(SESSION_HEADER) String s, @Valid @RequestBody RechargeRequest r) {
        return ResponseEntity.ok(wallet.requestRecharge(me(s), r));
    }
}
