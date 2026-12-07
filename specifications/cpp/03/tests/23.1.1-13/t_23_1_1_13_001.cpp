#include <cassert>
#include <stdexcept>
#include <vector>

int main() {
    std::vector<int> v(2, 5);
    assert(v.at(1) == 5);
    bool thrown = false;
    try {
        v.at(2);
    } catch (const std::out_of_range&) {
        thrown = true;
    }
    assert(thrown);
    return 0;
}
