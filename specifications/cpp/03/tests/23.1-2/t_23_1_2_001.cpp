#include <cassert>
#include <vector>

int main() {
    std::vector<std::vector<int> > a(2, std::vector<int>(3, 1));
    std::vector<std::vector<int> > b(a);
    assert(b.size() == 2);
    assert(b[0].size() == 3);
    return 0;
}
