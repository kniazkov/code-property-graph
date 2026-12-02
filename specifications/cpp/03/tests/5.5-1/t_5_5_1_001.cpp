#include <cassert>

struct Item {
    int value;
};

int main() {
    int Item::* member = &Item::value;
    Item object;
    object.value = 3;
    assert(object.*member == 3);
    return 0;
}
