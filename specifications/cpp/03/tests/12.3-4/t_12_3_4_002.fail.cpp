struct X {
    operator int() const { return 1; }
};
struct Y {
    operator X() const { return X(); }
};

int main() {
    Y a;
    int b = a;
    return b;
}
