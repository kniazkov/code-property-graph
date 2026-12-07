#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(2);
    v.push_back(3);
    std::vector<int>::iterator it = v.erase(v.begin(), v.begin() + 2);
    assert(*it == 3);
    return 0;
}
