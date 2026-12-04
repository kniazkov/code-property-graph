#include <cassert>

struct E {
    E() { }
    E(const E&) { }
    ~E() { }
};

int main() {
    try {
        throw E();
    } catch (E&) {
        assert(true);
    }
    return 0;
}
