#include <cassert>

struct Item {
    Item() { throw 1; }
};

int main() {
    bool caught = false;
    try {
        new Item;
    } catch (int) {
        caught = true;
    }
    assert(caught);
    return 0;
}
