struct M { };

struct N {
    operator int() const { return 0; }
};

int main() {
    N n;
    M m = static_cast<M>(n);
    return 0;
}
