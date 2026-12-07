#include <algorithm>
#include <cassert>
#include <locale>
#include <string>
#include <vector>

int main() {
    std::vector<std::string> v;
    v.push_back("b");
    v.push_back("a");
    std::sort(v.begin(), v.end(), std::locale());
    assert(v[0] == "a");
    return 0;
}
