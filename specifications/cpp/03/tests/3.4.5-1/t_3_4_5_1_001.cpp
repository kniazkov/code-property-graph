#include <cassert>

struct Box {
    template <typename T>
    int get() { return 1; }
};

int main() {
    Box b;
    assert(b.get<int>() == 1);
    return 0;
}
