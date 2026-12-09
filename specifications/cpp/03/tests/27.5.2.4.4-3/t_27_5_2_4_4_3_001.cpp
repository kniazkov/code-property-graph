#include <streambuf>

struct B : std::streambuf {
protected:
    int_type pbackfail(int_type) { return traits_type::to_int_type('z'); }
};

int main() {
    B b;
    return (b.sungetc() == 'z') ? 0 : 1;
}
