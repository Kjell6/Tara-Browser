/** Passes what a document's scripts say on to the page's Java side. */
export class TaraPageParent extends JSWindowActorParent {
  get dispatcher() {
    const browser = this.browsingContext?.top?.embedderElement;
    return browser?.documentGlobal?.WindowEventDispatcher;
  }

  receiveMessage({ name, data }) {
    const message = {
      ...data,
      top: this.browsingContext === this.browsingContext?.top,
      origin: this.manager?.documentPrincipal?.originNoSuffix || "",
    };
    switch (name) {
      case "Bridge":
        this.dispatcher?.sendRequest("Tara:Bridge", message);
        return undefined;
      case "Cosmetics":
        return this.dispatcher?.sendRequestForResult("Tara:Cosmetics", message);
    }
    return undefined;
  }
}
