#include <cassert>

struct Item {
    int value;
};

int main() {
    Item object;
    Item* pointer = &object;
    assert(pointer == &object);
    return 0;
}
