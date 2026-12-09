#include <streambuf>

struct B : std::streambuf {
protected:
    int_type underflow() { return traits_type::to_int_type('z'); }
};

int main() {
    B b;
    return (b.sgetc() == 'z') ? 0 : 1;
}
