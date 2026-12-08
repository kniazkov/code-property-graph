#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    std::vector<int>::iterator it = v.begin();
    assert(*it == 1);
    return 0;
}
