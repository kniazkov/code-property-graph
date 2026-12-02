#include <cassert>

template <typename T>
struct Holder {
    struct Inner {
        int value;
    };
};

int main() {
    Holder<int>::Inner i;
    i.value = 3;
    assert(i.value == 3);
    return 0;
}
