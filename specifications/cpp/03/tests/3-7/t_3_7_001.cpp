struct Number {
    operator int() const { return 1; }
};

int main() {
    Number number;
    return static_cast<int>(number) == 1 ? 0 : 1;
}
