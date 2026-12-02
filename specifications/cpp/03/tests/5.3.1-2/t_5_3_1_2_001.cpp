#include <cassert>

struct Holder {
    int value;
};

int main() {
    int Holder::* member = &Holder::value;
    Holder object;
    object.value = 1;
    assert(object.*member == 1);
    return 0;
}
