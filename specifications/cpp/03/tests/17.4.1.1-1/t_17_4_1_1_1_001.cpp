#include <cassert>
#include <vector>
#include <string>

#define LIB_MACRO 3

int main() {
    int value = LIB_MACRO;
    std::vector<int> container;
    std::string text("x");
    assert(value == 3);
    assert(container.empty());
    assert(text.size() == 1);
    return 0;
}
