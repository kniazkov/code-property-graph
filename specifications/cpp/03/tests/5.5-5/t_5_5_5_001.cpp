#include <cassert>

struct Item {
    mutable int value;
};

int main() {
    int Item::* member = &Item::value;
    Item object;
    object.*member = 1;
    assert(object.value == 1);
    return 0;
}
