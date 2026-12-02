#include <cassert>

struct Item;

int main() {
    Item* pointer = 0;
    Item* same = (Item*)pointer;
    assert(same == 0);
    return 0;
}
