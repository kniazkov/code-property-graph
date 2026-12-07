#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.rfind("bc") == 4);
    return 0;
}
