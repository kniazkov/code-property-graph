#include <streambuf>

struct B : std::streambuf {
    int calls;
    B() : calls(0) {}
protected:
    std::streambuf::pos_type seekpos(std::streambuf::pos_type, std::ios_base::openmode) {
        ++calls;
        return std::streampos(0);
    }
};

int main() {
    B b;
    b.pubseekpos(std::streampos(0));
    return (b.calls == 1) ? 0 : 1;
}
