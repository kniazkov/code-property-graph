#include <cassert>

struct Add {
    int operator()(int a, int b) const {
        return a + b;
    }
};

int main() {
    Add add;
    assert(add(2, 3) == 5);
    return 0;
}
