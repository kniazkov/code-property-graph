#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    std::string t("xxcdyy");
    s.append(t, 2, 2);
    assert(s == "abcd");
    return 0;
}
