#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    std::vector<int>::iterator i = v.begin();
    std::vector<int>::const_iterator ci = v.begin();
    assert(i == ci);
    assert(!(i != ci));
    return 0;
}
