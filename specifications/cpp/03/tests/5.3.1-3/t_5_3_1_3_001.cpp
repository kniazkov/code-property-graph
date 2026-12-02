#include <cassert>

struct Holder {
    int value;
};

int main() {
    int Holder::* member = &Holder::value;
    assert(member != 0);
    return 0;
}
