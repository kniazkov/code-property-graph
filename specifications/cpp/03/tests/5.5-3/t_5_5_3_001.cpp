#include <cassert>

struct Item {
    int value;
};

int main() {
    int Item::* member = &Item::value;
    Item object;
    Item* pointer = &object;
    pointer->*member = 4;
    assert(object.value == 4);
    return 0;
}
