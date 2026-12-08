%% mod_hg_clear.erl
%%
%% Shared clear-history hook for ejabberd + HaliGali.
%%
%% The Android client sends an ordinary XMPP chat message whose body starts
%% with "HGCLEAR1:". For a direct chat this hook removes MAM archive entries
%% for BOTH participants with each other, not only one side or only new
%% messages. No XEP extension or ejabberd admin command is invented: purging
%% calls the verified exported mod_mam:remove_mam_for_user_with_peer/3.
%%
%% Enable in ejabberd.yml:
%%   modules:
%%     mod_hg_clear: {}
%%
%% The .beam must be placed in the same ebin directory as ejabberd modules
%% (or another directory on the Erlang code path). Reload ejabberd after
%% adding it. Do not expose admin APIs for this operation.

-module(mod_hg_clear).
-behaviour(gen_mod).

-export([start/2, stop/1, mod_options/1, mod_doc/0, depends/2,
         on_user_send_packet/1, on_user_receive_packet/1]).

-define(CLEAR_PREFIX, <<"HGCLEAR1:">>).
-define(HOOK_SEQ, 100).

start(Host, _Opts) ->
    ejabberd_hooks:add(user_send_packet, Host, ?MODULE, on_user_send_packet, ?HOOK_SEQ),
    ejabberd_hooks:add(user_receive_packet, Host, ?MODULE, on_user_receive_packet, ?HOOK_SEQ),
    ok.

stop(Host) ->
    ejabberd_hooks:delete(user_send_packet, Host, ?MODULE, on_user_send_packet, ?HOOK_SEQ),
    ejabberd_hooks:delete(user_receive_packet, Host, ?MODULE, on_user_receive_packet, ?HOOK_SEQ),
    ok.

mod_options(_Host) -> [].
mod_doc() -> #{}.
depends(_Host, _Opts) -> [].

%% ejabberd user_send_packet hooks receive {Packet, C2SState}; return it unchanged.
on_user_send_packet({Packet, _State}=Arg)
        when is_tuple(Packet), element(1, Packet) =:= message ->
    try
        case is_clear_body(packet_body(Packet)) of
            true -> purge_between(element(5, Packet), element(6, Packet));
            false -> ok
        end
    catch
        Class:Reason ->
            logger:warning("mod_hg_clear send failed class=~p reason=~p", [Class, Reason])
    end,
    Arg;
on_user_send_packet(Arg) ->
    Arg.

%% Run after mod_mam on the recipient too, removing the clear control itself.
on_user_receive_packet(Packet)
        when is_tuple(Packet), element(1, Packet) =:= message ->
    try
        case is_clear_body(packet_body(Packet)) of
            true -> purge_between(element(5, Packet), element(6, Packet));
            false -> ok
        end
    catch
        Class:Reason ->
            logger:warning("mod_hg_clear recv failed class=~p reason=~p", [Class, Reason])
    end,
    Packet;
on_user_receive_packet(Arg) ->
    Arg.

is_clear_body(Body) when is_binary(Body) ->
    PrefixSize = byte_size(?CLEAR_PREFIX),
    byte_size(Body) > PrefixSize
        andalso binary:part(Body, 0, PrefixSize) =:= ?CLEAR_PREFIX;
is_clear_body(_) ->
    false.

%% xmpp message record: body is field 8; body text uses {text, Lang, Binary}.
packet_body(Packet) ->
    case element(8, Packet) of
        [{text, _Lang, Body} | _] when is_binary(Body) -> Body;
        [{text, Body} | _] when is_binary(Body) -> Body;
        _ -> <<>>
    end.

purge_between(From, To) ->
    FromUser = element(2, From),
    FromHost = element(3, From),
    ToUser = element(2, To),
    ToHost = element(3, To),
    FromBare = bare(From),
    ToBare = bare(To),
    purge_for_user(FromUser, FromHost, ToBare),
    purge_for_user(ToUser, ToHost, FromBare),
    ok.

purge_for_user(User, Host, With)
        when is_binary(User), is_binary(Host), is_binary(With) ->
    %% Verified ejabberd 26 API: mod_mam:remove_mam_for_user_with_peer/3
    %% is registered as ejabberd command remove_mam_for_user_with_peer.
    Result = mod_mam:remove_mam_for_user_with_peer(User, Host, With),
    logger:info("mod_hg_clear removed MAM result=~p", [Result]),
    ok;
purge_for_user(_User, _Host, _With) ->
    ok.

bare(Jid) ->
    User = element(2, Jid),
    Server = element(3, Jid),
    jid:to_string(jid:make(User, Server, <<>>)).
