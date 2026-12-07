#include <cassert>
#include <vector>

int main() {
    std::vector<int> z(100, 1);
    assert(z.size() == 100);
    assert(z[0] == 1);
    return 0;
}
