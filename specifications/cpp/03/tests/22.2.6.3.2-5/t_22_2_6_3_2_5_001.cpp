#include <cassert>
#include <locale>
#include <string>

struct my_money : std::moneypunct<char> {
    std::string do_positive_sign() const { return "+"; }
    std::string do_negative_sign() const { return "-"; }
};

int main() {
    std::locale loc(std::locale::classic(), new my_money);
    const std::moneypunct<char>& mp = std::use_facet<std::moneypunct<char> >(loc);
    assert(mp.positive_sign() == "+");
    assert(mp.negative_sign() == "-");
    return 0;
}
