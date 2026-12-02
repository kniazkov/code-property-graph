struct Holder {
    int value;
};

Holder global;

int main() {
    Holder local;
    Holder* heap = new Holder;
    delete heap;
    (void)global;
    (void)local;
    return 0;
}
