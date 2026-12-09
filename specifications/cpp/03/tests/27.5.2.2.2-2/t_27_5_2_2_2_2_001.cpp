#include <streambuf>

struct B : std::streambuf {
    int calls;
    B() : calls(0) {}
protected:
    std::streambuf::pos_type seekoff(std::streambuf::off_type, std::ios_base::seekdir, std::ios_base::openmode) {
        ++calls;
        return std::streampos(0);
    }
};

int main() {
    B b;
    b.pubseekoff(0, std::ios_base::beg);
    return (b.calls == 1) ? 0 : 1;
}
