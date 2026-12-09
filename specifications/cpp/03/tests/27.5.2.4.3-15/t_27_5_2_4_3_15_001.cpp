#include <streambuf>

struct B : std::streambuf {
    char data[2];
    B() { data[0] = 'x'; data[1] = 'y'; }
protected:
    int_type underflow() { return traits_type::to_int_type(data[0]); }
    int_type uflow() {
        setg(data, data + 1, data + 2);
        return traits_type::to_int_type(data[0]);
    }
};

int main() {
    B b;
    return (b.sbumpc() == 'x') ? 0 : 1;
}
