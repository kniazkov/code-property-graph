#include <cassert>

struct Item {
    int value;
};

int main() {
    const int Item::* source = &Item::value;
    int Item::* target = const_cast<int Item::*>(source);
    assert(target == source);
    return 0;
}
