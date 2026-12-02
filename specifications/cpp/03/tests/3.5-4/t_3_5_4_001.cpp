#include <cassert>

int shared = 1;
class Widget { };
enum Color { red };

int main() {
    assert(shared == 1);
    assert(red == 0);
    return 0;
}
