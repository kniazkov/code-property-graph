#include <cassert>

struct Item {
    Item() : value(1) {}
    int value;
};

int main() {
    Item* pointer = new Item;
    assert(pointer->value == 1);
    delete pointer;
    return 0;
}
