#include <streambuf>

struct B : std::streambuf {
protected:
    int_type uflow() { return traits_type::eof(); }
};

int main() {
    B b;
    return (b.sbumpc() == std::char_traits<char>::eof()) ? 0 : 1;
}
