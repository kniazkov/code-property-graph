struct Global {
    int value;
};

int main() {
    Global g;
    g.missing::value = 1;
    return 0;
}
