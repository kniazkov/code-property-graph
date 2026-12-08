#include <cassert>
#include <vector>

int main() {
    std::vector<int> v(3, 1);
    std::vector<int>::iterator i = v.begin();
    std::vector<int>::iterator j = v.end();
    while (i != j) ++i;
    assert(i == j);
    return 0;
}
